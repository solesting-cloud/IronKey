package com.ironkey.app.data

import android.content.Context
import android.net.Uri
import com.ironkey.app.security.BackupManager
import com.ironkey.app.security.CryptoEngine
import com.ironkey.app.security.VaultPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.crypto.Cipher

enum class VaultState {
    LOADING,
    UNINITIALIZED,
    LOCKED,
    UNLOCKED
}

class VaultSessionManager(private val context: Context) {

    val preferences = VaultPreferences(context)

    private val _state = MutableStateFlow(VaultState.LOADING)
    val state: StateFlow<VaultState> = _state.asStateFlow()

    private val _incomingImportUri = MutableStateFlow<Uri?>(null)
    val incomingImportUri: StateFlow<Uri?> = _incomingImportUri.asStateFlow()

    private val _openGeneratorOnStart = MutableStateFlow(false)
    val openGeneratorOnStart: StateFlow<Boolean> = _openGeneratorOnStart.asStateFlow()

    fun requestOpenGenerator() {
        _openGeneratorOnStart.value = true
    }

    fun consumeOpenGenerator(): Boolean {
        val v = _openGeneratorOnStart.value
        _openGeneratorOnStart.value = false
        return v
    }

    fun setIncomingImportUri(uri: Uri?) {
        _incomingImportUri.value = uri
    }

    fun consumeIncomingImportUri(): Uri? {
        val u = _incomingImportUri.value
        _incomingImportUri.value = null
        return u
    }

    @Volatile
    private var currentDek: ByteArray? = null

    @Volatile
    private var database: VaultDatabase? = null

    private var backgroundTimestamp: Long = 0L

    @Volatile
    private var suppressNextAutoLock: Boolean = false

    @Volatile
    private var pendingSafPassword: CharArray? = null

    fun prepareSafOperation(password: CharArray) {
        CryptoEngine.wipe(pendingSafPassword)
        pendingSafPassword = password.copyOf()
        CryptoEngine.wipe(password)
        suppressNextAutoLock = true
    }

    fun consumeSafPassword(): CharArray? {
        val pw = pendingSafPassword
        pendingSafPassword = null
        return pw
    }

    fun suppressNextAutoLockOnce() {
        suppressNextAutoLock = true
    }

    suspend fun refreshInitialState() {
        val cfg = preferences.getConfig()
        _state.value = when {
            !cfg.isInitialized -> VaultState.UNINITIALIZED
            database != null && currentDek != null -> VaultState.UNLOCKED
            else -> VaultState.LOCKED
        }
    }

    private suspend fun storeMasterPasswordWrappedWithDek(masterPassword: CharArray, dek: ByteArray) {
        val pwBytes = masterPassword.concatToString().toByteArray(Charsets.UTF_8)
        try {
            val enc = CryptoEngine.encryptAesGcm(pwBytes, dek)
            preferences.saveDekWrappedMasterPassword(
                ciphertextB64 = CryptoEngine.toBase64(enc.ciphertext),
                ivB64 = CryptoEngine.toBase64(enc.iv)
            )
        } finally {
            CryptoEngine.wipe(pwBytes)
        }
    }

    suspend fun getUnlockedMasterPassword(): String {
        val dek = currentDek ?: return ""
        val cfg = preferences.getConfig()
        val ctB64 = cfg.dekWrappedMasterB64 ?: return ""
        val ivB64 = cfg.dekWrappedMasterIvB64 ?: return ""
        return try {
            val plain = CryptoEngine.decryptAesGcm(
                CryptoEngine.fromBase64(ctB64),
                CryptoEngine.fromBase64(ivB64),
                dek
            )
            val str = plain.toString(Charsets.UTF_8)
            CryptoEngine.wipe(plain)
            str
        } catch (_: Exception) {
            ""
        }
    }

    suspend fun createNewVault(masterPassword: CharArray): Result<Unit> = runCatching {
        val dek = CryptoEngine.generateDek()
        val salt = CryptoEngine.randomBytes(16)
        val kek = CryptoEngine.deriveKeyArgon2id(masterPassword, salt)
        try {
            val wrapped = CryptoEngine.encryptAesGcm(dek, kek)
            preferences.saveMasterSlot(
                saltB64 = CryptoEngine.toBase64(salt),
                wrappedDekB64 = CryptoEngine.toBase64(wrapped.ciphertext),
                ivB64 = CryptoEngine.toBase64(wrapped.iv)
            )
            storeMasterPasswordWrappedWithDek(masterPassword, dek)
            openDatabaseWithDek(dek)
        } finally {
            CryptoEngine.wipe(kek)
            CryptoEngine.wipe(masterPassword)
        }
    }

    suspend fun unlockWithMasterPassword(masterPassword: CharArray): Result<Unit> = runCatching {
        val cfg = preferences.getConfig()
        val salt = CryptoEngine.fromBase64(cfg.masterSaltB64 ?: error("Vault non inizializzato"))
        val wrappedDek = CryptoEngine.fromBase64(cfg.masterWrappedDekB64 ?: error("Slot master mancante"))
        val iv = CryptoEngine.fromBase64(cfg.masterWrappedIvB64 ?: error("IV master mancante"))

        val kek = CryptoEngine.deriveKeyArgon2id(masterPassword, salt)
        val dek = try {
            CryptoEngine.decryptAesGcm(wrappedDek, iv, kek)
        } catch (_: Exception) {
            CryptoEngine.wipe(masterPassword)
            error("Master Password errata")
        } finally {
            CryptoEngine.wipe(kek)
        }
        try {
            storeMasterPasswordWrappedWithDek(masterPassword, dek)
            preferences.updateLastMasterAuth()
            openDatabaseWithDek(dek)
        } finally {
            CryptoEngine.wipe(masterPassword)
        }
    }

    suspend fun setQuickPin(pin: CharArray): Result<Unit> = runCatching {
        val dek = currentDek ?: error("Vault bloccato")
        require(pin.size == 6 && pin.all { it.isDigit() }) { "Il PIN deve essere di 6 cifre" }
        val salt = CryptoEngine.randomBytes(16)
        val kek = CryptoEngine.deriveKeyPbkdf2(pin, salt, 120_000)
        try {
            val wrapped = CryptoEngine.encryptAesGcm(dek, kek)
            preferences.savePinSlot(
                saltB64 = CryptoEngine.toBase64(salt),
                wrappedDekB64 = CryptoEngine.toBase64(wrapped.ciphertext),
                ivB64 = CryptoEngine.toBase64(wrapped.iv)
            )
        } finally {
            CryptoEngine.wipe(kek)
            CryptoEngine.wipe(pin)
        }
    }

    suspend fun unlockWithQuickPin(pin: CharArray): Result<Unit> = runCatching {
        val cfg = preferences.getConfig()
        require(cfg.pinEnabled) { "PIN rapido non attivo" }
        val salt = CryptoEngine.fromBase64(cfg.pinSaltB64 ?: error("Slot PIN mancante"))
        val wrappedDek = CryptoEngine.fromBase64(cfg.pinWrappedDekB64 ?: error("DEK PIN mancante"))
        val iv = CryptoEngine.fromBase64(cfg.pinWrappedIvB64 ?: error("IV PIN mancante"))

        val kek = CryptoEngine.deriveKeyPbkdf2(pin, salt, 120_000)
        val dek = try {
            CryptoEngine.decryptAesGcm(wrappedDek, iv, kek)
        } catch (_: Exception) {
            error("PIN rapido errato")
        } finally {
            CryptoEngine.wipe(kek)
            CryptoEngine.wipe(pin)
        }
        openDatabaseWithDek(dek)
    }

    suspend fun enableBiometricsWithCipher(authenticatedCipher: Cipher): Result<Unit> = runCatching {
        val dek = currentDek ?: error("Vault bloccato")
        val wrapped = authenticatedCipher.doFinal(dek)
        val iv = authenticatedCipher.iv
        preferences.saveBiometricSlot(
            wrappedDekB64 = CryptoEngine.toBase64(wrapped),
            ivB64 = CryptoEngine.toBase64(iv)
        )
    }

    suspend fun unlockWithBiometricCipher(authenticatedCipher: Cipher): Result<Unit> = runCatching {
        val cfg = preferences.getConfig()
        val wrappedDek = CryptoEngine.fromBase64(cfg.biometricWrappedDekB64 ?: error("Biometria non configurata"))
        val dek = authenticatedCipher.doFinal(wrappedDek)
        openDatabaseWithDek(dek)
    }

    suspend fun changeMasterPassword(currentPassword: CharArray, newPassword: CharArray): Result<Unit> = runCatching {
        val cfg = preferences.getConfig()
        val salt = CryptoEngine.fromBase64(cfg.masterSaltB64 ?: error("Vault non inizializzato"))
        val wrappedDek = CryptoEngine.fromBase64(cfg.masterWrappedDekB64 ?: error("Slot master mancante"))
        val iv = CryptoEngine.fromBase64(cfg.masterWrappedIvB64 ?: error("IV master mancante"))

        val oldKek = CryptoEngine.deriveKeyArgon2id(currentPassword, salt)
        val dek = try {
            CryptoEngine.decryptAesGcm(wrappedDek, iv, oldKek)
        } catch (_: Exception) {
            error("Password attuale errata")
        } finally {
            CryptoEngine.wipe(oldKek)
            CryptoEngine.wipe(currentPassword)
        }

        val newSalt = CryptoEngine.randomBytes(16)
        val newKek = CryptoEngine.deriveKeyArgon2id(newPassword, newSalt)
        try {
            val rewrapped = CryptoEngine.encryptAesGcm(dek, newKek)
            preferences.saveMasterSlot(
                saltB64 = CryptoEngine.toBase64(newSalt),
                wrappedDekB64 = CryptoEngine.toBase64(rewrapped.ciphertext),
                ivB64 = CryptoEngine.toBase64(rewrapped.iv)
            )
            storeMasterPasswordWrappedWithDek(newPassword, dek)
        } finally {
            CryptoEngine.wipe(newKek)
            CryptoEngine.wipe(newPassword)
            CryptoEngine.wipe(dek)
        }
    }

    suspend fun triggerSilentAutoBackupIfEnabled() {
        val cfg = preferences.getConfig()
        if (!cfg.autoBackupEnabled) return
        val activeDao = dao() ?: return
        val masterPwStr = getUnlockedMasterPassword()
        if (masterPwStr.isBlank()) return
        val pwChars = masterPwStr.toCharArray()
        try {
            val all = activeDao.getAllActiveEntries()
            if (all.isNotEmpty()) {
                BackupManager.exportAutoBackupToDownloads(context, all, pwChars)
                preferences.updateLastSyncTimestamp()
            }
        } finally {
            CryptoEngine.wipe(pwChars)
        }
    }

    private fun openDatabaseWithDek(dek: ByteArray) {
        database?.close()
        CryptoEngine.wipe(currentDek)
        currentDek = dek.copyOf()
        database = VaultDatabase.open(context, dek)
        CryptoEngine.wipe(dek)
        _state.value = VaultState.UNLOCKED
    }

    fun dao(): VaultDao? = database?.vaultDao()

    fun isUnlocked(): Boolean = _state.value == VaultState.UNLOCKED && database != null

    fun lock() {
        database?.close()
        database = null
        CryptoEngine.wipe(currentDek)
        currentDek = null
        CryptoEngine.wipe(pendingSafPassword)
        pendingSafPassword = null
        if (_state.value == VaultState.UNLOCKED) {
            _state.value = VaultState.LOCKED
        }
    }

    fun onAppBackgrounded() {
        backgroundTimestamp = System.currentTimeMillis()
    }

    suspend fun onAppForegrounded() {
        if (_state.value != VaultState.UNLOCKED) return
        if (suppressNextAutoLock) {
            suppressNextAutoLock = false
            backgroundTimestamp = 0L
            return
        }
        val timeout = preferences.getConfig().autoLockSeconds
        if (timeout == 0) {
            lock()
            return
        }
        if (backgroundTimestamp > 0L) {
            val elapsedSec = (System.currentTimeMillis() - backgroundTimestamp) / 1000L
            if (elapsedSec >= timeout) {
                lock()
            }
        }
        backgroundTimestamp = 0L
    }
}

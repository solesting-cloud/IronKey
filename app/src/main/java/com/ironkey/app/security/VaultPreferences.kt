package com.ironkey.app.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "ironkey_meta")

data class VaultSecurityConfig(
    val isInitialized: Boolean = false,
    val masterSaltB64: String? = null,
    val masterWrappedDekB64: String? = null,
    val masterWrappedIvB64: String? = null,
    val dekWrappedMasterB64: String? = null,
    val dekWrappedMasterIvB64: String? = null,
    val pinEnabled: Boolean = false,
    val pinSaltB64: String? = null,
    val pinWrappedDekB64: String? = null,
    val pinWrappedIvB64: String? = null,
    val biometricEnabled: Boolean = false,
    val biometricWrappedDekB64: String? = null,
    val biometricWrappedIvB64: String? = null,
    val autoLockSeconds: Int = 60,
    val clipboardClearSeconds: Int = 30,
    val darkTheme: Boolean = true,
    val autoBackupEnabled: Boolean = false,
    val requirePasswordOnImport: Boolean = false,
    val linkedSyncUri: String? = null,
    val lastSyncTimestamp: Long = 0L,
    val lastMasterAuthTimestamp: Long = 0L
)

class VaultPreferences(private val context: Context) {

    private object Keys {
        val IS_INITIALIZED = booleanPreferencesKey("is_initialized")
        val MASTER_SALT = stringPreferencesKey("master_salt")
        val MASTER_WRAPPED_DEK = stringPreferencesKey("master_wrapped_dek")
        val MASTER_WRAPPED_IV = stringPreferencesKey("master_wrapped_iv")
        val DEK_WRAPPED_MASTER = stringPreferencesKey("dek_wrapped_master")
        val DEK_WRAPPED_MASTER_IV = stringPreferencesKey("dek_wrapped_master_iv")
        val PIN_ENABLED = booleanPreferencesKey("pin_enabled")
        val PIN_SALT = stringPreferencesKey("pin_salt")
        val PIN_WRAPPED_DEK = stringPreferencesKey("pin_wrapped_dek")
        val PIN_WRAPPED_IV = stringPreferencesKey("pin_wrapped_iv")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        val BIOMETRIC_WRAPPED_DEK = stringPreferencesKey("biometric_wrapped_dek")
        val BIOMETRIC_WRAPPED_IV = stringPreferencesKey("biometric_wrapped_iv")
        val AUTO_LOCK_SECONDS = intPreferencesKey("auto_lock_seconds")
        val CLIPBOARD_CLEAR_SECONDS = intPreferencesKey("clipboard_clear_seconds")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val AUTO_BACKUP_ENABLED = booleanPreferencesKey("auto_backup_enabled")
        val REQUIRE_PASSWORD_ON_IMPORT = booleanPreferencesKey("require_password_on_import")
        val LINKED_SYNC_URI = stringPreferencesKey("linked_sync_uri")
        val LAST_SYNC_TS = longPreferencesKey("last_sync_ts")
        val LAST_MASTER_AUTH_TS = longPreferencesKey("last_master_auth_ts")
    }

    val configFlow: Flow<VaultSecurityConfig> = context.dataStore.data.map { prefs ->
        VaultSecurityConfig(
            isInitialized = prefs[Keys.IS_INITIALIZED] ?: false,
            masterSaltB64 = prefs[Keys.MASTER_SALT],
            masterWrappedDekB64 = prefs[Keys.MASTER_WRAPPED_DEK],
            masterWrappedIvB64 = prefs[Keys.MASTER_WRAPPED_IV],
            dekWrappedMasterB64 = prefs[Keys.DEK_WRAPPED_MASTER],
            dekWrappedMasterIvB64 = prefs[Keys.DEK_WRAPPED_MASTER_IV],
            pinEnabled = prefs[Keys.PIN_ENABLED] ?: false,
            pinSaltB64 = prefs[Keys.PIN_SALT],
            pinWrappedDekB64 = prefs[Keys.PIN_WRAPPED_DEK],
            pinWrappedIvB64 = prefs[Keys.PIN_WRAPPED_IV],
            biometricEnabled = prefs[Keys.BIOMETRIC_ENABLED] ?: false,
            biometricWrappedDekB64 = prefs[Keys.BIOMETRIC_WRAPPED_DEK],
            biometricWrappedIvB64 = prefs[Keys.BIOMETRIC_WRAPPED_IV],
            autoLockSeconds = prefs[Keys.AUTO_LOCK_SECONDS] ?: 60,
            clipboardClearSeconds = prefs[Keys.CLIPBOARD_CLEAR_SECONDS] ?: 30,
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            autoBackupEnabled = prefs[Keys.AUTO_BACKUP_ENABLED] ?: false,
            requirePasswordOnImport = prefs[Keys.REQUIRE_PASSWORD_ON_IMPORT] ?: false,
            linkedSyncUri = prefs[Keys.LINKED_SYNC_URI],
            lastSyncTimestamp = prefs[Keys.LAST_SYNC_TS] ?: 0L,
            lastMasterAuthTimestamp = prefs[Keys.LAST_MASTER_AUTH_TS] ?: 0L
        )
    }

    suspend fun getConfig(): VaultSecurityConfig = configFlow.first()

    suspend fun saveMasterSlot(saltB64: String, wrappedDekB64: String, ivB64: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.IS_INITIALIZED] = true
            prefs[Keys.MASTER_SALT] = saltB64
            prefs[Keys.MASTER_WRAPPED_DEK] = wrappedDekB64
            prefs[Keys.MASTER_WRAPPED_IV] = ivB64
            prefs[Keys.LAST_MASTER_AUTH_TS] = System.currentTimeMillis()
        }
    }

    suspend fun saveDekWrappedMasterPassword(ciphertextB64: String, ivB64: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DEK_WRAPPED_MASTER] = ciphertextB64
            prefs[Keys.DEK_WRAPPED_MASTER_IV] = ivB64
        }
    }

    suspend fun savePinSlot(saltB64: String, wrappedDekB64: String, ivB64: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.PIN_ENABLED] = true
            prefs[Keys.PIN_SALT] = saltB64
            prefs[Keys.PIN_WRAPPED_DEK] = wrappedDekB64
            prefs[Keys.PIN_WRAPPED_IV] = ivB64
        }
    }

    suspend fun clearPinSlot() {
        context.dataStore.edit { prefs ->
            prefs[Keys.PIN_ENABLED] = false
            prefs.remove(Keys.PIN_SALT)
            prefs.remove(Keys.PIN_WRAPPED_DEK)
            prefs.remove(Keys.PIN_WRAPPED_IV)
        }
    }

    suspend fun saveBiometricSlot(wrappedDekB64: String, ivB64: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.BIOMETRIC_ENABLED] = true
            prefs[Keys.BIOMETRIC_WRAPPED_DEK] = wrappedDekB64
            prefs[Keys.BIOMETRIC_WRAPPED_IV] = ivB64
        }
    }

    suspend fun clearBiometricSlot() {
        KeystoreManager.deleteBiometricKey()
        context.dataStore.edit { prefs ->
            prefs[Keys.BIOMETRIC_ENABLED] = false
            prefs.remove(Keys.BIOMETRIC_WRAPPED_DEK)
            prefs.remove(Keys.BIOMETRIC_WRAPPED_IV)
        }
    }

    suspend fun updateLastMasterAuth() {
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_MASTER_AUTH_TS] = System.currentTimeMillis()
        }
    }

    suspend fun setAutoLockSeconds(seconds: Int) {
        context.dataStore.edit { it[Keys.AUTO_LOCK_SECONDS] = seconds }
    }

    suspend fun setClipboardClearSeconds(seconds: Int) {
        context.dataStore.edit { it[Keys.CLIPBOARD_CLEAR_SECONDS] = seconds }
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun setAutoBackupEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_BACKUP_ENABLED] = enabled }
    }

    suspend fun setRequirePasswordOnImport(enabled: Boolean) {
        context.dataStore.edit { it[Keys.REQUIRE_PASSWORD_ON_IMPORT] = enabled }
    }

    suspend fun setLinkedSyncUri(uri: String?) {
        context.dataStore.edit { prefs ->
            if (uri == null) prefs.remove(Keys.LINKED_SYNC_URI)
            else prefs[Keys.LINKED_SYNC_URI] = uri
        }
    }

    suspend fun updateLastSyncTimestamp() {
        context.dataStore.edit { it[Keys.LAST_SYNC_TS] = System.currentTimeMillis() }
    }
}

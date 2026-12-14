package com.ironkey.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.ironkey.app.data.VaultEntry
import com.ironkey.app.data.VaultSessionManager
import com.ironkey.app.security.KeystoreManager
import com.ironkey.app.ui.components.IronCard
import com.ironkey.app.ui.theme.IronColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    activity: FragmentActivity,
    session: VaultSessionManager,
    trashEntries: List<VaultEntry>,
    onExportDriveFile: (CharArray) -> Unit,
    onQuickSyncLinkedDrive: (CharArray) -> Unit,
    onImportDriveFile: (CharArray) -> Unit,
    onImportExcelOrCsv: () -> Unit,
    onRestoreTrash: (String) -> Unit,
    onEmptyTrash: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val config by session.preferences.configFlow.collectAsState(initial = null)
    val scope = rememberCoroutineScope()

    var passwordDialogMode by remember { mutableStateOf<String?>(null) } // "EXPORT", "SYNC", "IMPORT"
    var dialogPassword by remember { mutableStateOf("") }
    var showChangeMasterDialog by remember { mutableStateOf(false) }
    var showTrashDialog by remember { mutableStateOf(false) }

    val biometricAvailable = remember {
        BiometricManager.from(activity)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun enrollBiometrics() {
        val cipher = try {
            KeystoreManager.getEncryptCipher()
        } catch (e: Exception) {
            onShowMessage("Errore Keystore: ${e.message}")
            return
        }
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val authedCipher = result.cryptoObject?.cipher ?: return
                    scope.launch {
                        session.enableBiometricsWithCipher(authedCipher)
                            .onSuccess { onShowMessage("Sblocco biometrico hardware attivato") }
                            .onFailure { onShowMessage("Errore: ${it.message}") }
                    }
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Attiva Biometria IronKey")
            .setSubtitle("Protegge la chiave del vault nel chip hardware")
            .setNegativeButtonText("Annulla")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()
        prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("IMPOSTAZIONI", style = MaterialTheme.typography.headlineSmall)

        // 1. GOOGLE DRIVE & PC FILE SYNC (SAF - ZERO INTERNET)
        IronCard(modifier = Modifier.fillMaxWidth(), borderColor = IronColors.CyanAccent) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CloudSync, contentDescription = null, tint = IronColors.CyanAccent)
                    Spacer(Modifier.width(8.dp))
                    Text("Google Drive & File PC (.ironkey)", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    "Salva un singolo file cifrato AES-256-GCM direttamente su Google Drive tramite il selettore di sistema Android (zero permessi Internet). Apribile sul PC con IronKey-PC-Viewer.html.",
                    style = MaterialTheme.typography.bodySmall
                )

                val lastSync = config?.lastSyncTimestamp ?: 0L
                if (lastSync > 0L) {
                    val fmt = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ITALY) }
                    Text(
                        "Ultimo salvataggio: ${fmt.format(Date(lastSync))}",
                        style = MaterialTheme.typography.labelMedium,
                        color = IronColors.Emerald
                    )
                }

                if (!config?.linkedSyncUri.isNullOrBlank()) {
                    Button(
                        onClick = { passwordDialogMode = "SYNC"; dialogPassword = "" },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Rounded.Sync, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Aggiorna File Collegato (Drive)", fontWeight = FontWeight.Bold)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { passwordDialogMode = "EXPORT"; dialogPassword = "" },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Esporta .ironkey")
                    }
                    OutlinedButton(
                        onClick = { passwordDialogMode = "IMPORT"; dialogPassword = "" },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Importa .ironkey")
                    }
                }
            }
        }

        // 2. IMPORTAZIONE DA EXCEL (.xlsx / .csv)
        IronCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.TableChart, contentDescription = null, tint = IronColors.Emerald)
                    Spacer(Modifier.width(8.dp))
                    Text("Importa da Excel (.xlsx / .csv)", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    "Importa in blocco le password annotate su Excel. Colonne consigliate: Titolo | Username | Password | Sito | Categoria | Note (funziona anche con Chrome/Bitwarden CSV).",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedButton(
                    onClick = onImportExcelOrCsv,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Rounded.UploadFile, contentDescription = null, tint = IronColors.Emerald)
                    Spacer(Modifier.width(8.dp))
                    Text("Seleziona File Excel (.xlsx / .csv)", color = IronColors.Emerald)
                }
            }
        }

        // 3. AUTOFILL DI SISTEMA
        IronCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Android Autofill Service", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Abilita IronKey come servizio di compilazione automatica di sistema per compilare le password su Chrome e nelle app.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedButton(
                    onClick = {
                        val intent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE).apply {
                            data = Uri.parse("package:${activity.packageName}")
                        }
                        runCatching { activity.startActivity(intent) }
                            .onFailure { onShowMessage("Apri Impostazioni > Password e account > Compilazione automatica") }
                    },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Configura Autofill Android")
                }
            }
        }

        // 4. SICUREZZA & BIOMETRIA
        IronCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Sicurezza", style = MaterialTheme.typography.titleMedium)

                if (biometricAvailable) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Sblocco Biometrico (Hardware)", style = MaterialTheme.typography.bodyMedium)
                            Text("Android Keystore + CryptoObject", style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(
                            checked = config?.biometricEnabled == true,
                            onCheckedChange = { enabled ->
                                if (enabled) enrollBiometrics()
                                else scope.launch {
                                    session.preferences.clearBiometricSlot()
                                    onShowMessage("Biometria disattivata")
                                }
                            }
                        )
                    }
                }

                HorizontalDivider(color = IronColors.TitaniumBorder)

                Text("Blocco automatico in background", style = MaterialTheme.typography.bodyMedium)
                val currentAutoLock = config?.autoLockSeconds ?: 60
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Subito", 60 to "1 min", 300 to "5 min").forEach { (sec, lbl) ->
                        FilterChip(
                            selected = currentAutoLock == sec,
                            onClick = { scope.launch { session.preferences.setAutoLockSeconds(sec) } },
                            label = { Text(lbl) }
                        )
                    }
                }

                Text("Pulizia automatica appunti", style = MaterialTheme.typography.bodyMedium)
                val currentClip = config?.clipboardClearSeconds ?: 30
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15 to "15s", 30 to "30s", 60 to "60s").forEach { (sec, lbl) ->
                        FilterChip(
                            selected = currentClip == sec,
                            onClick = { scope.launch { session.preferences.setClipboardClearSeconds(sec) } },
                            label = { Text(lbl) }
                        )
                    }
                }

                HorizontalDivider(color = IronColors.TitaniumBorder)

                OutlinedButton(
                    onClick = { showChangeMasterDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Cambia Master Password")
                }

                OutlinedButton(
                    onClick = { showTrashDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Cestino (${trashEntries.size} elementi)")
                }
            }
        }
    }

    // Password prompt for Export / Sync / Import
    if (passwordDialogMode != null) {
        AlertDialog(
            onDismissRequest = { passwordDialogMode = null },
            title = {
                Text(
                    when (passwordDialogMode) {
                        "IMPORT" -> "Password del Backup .ironkey"
                        else -> "Password di cifratura .ironkey"
                    }
                )
            },
            text = {
                Column {
                    Text(
                        "Inserisci la Master Password (o una password dedicata) usata per cifrare/decifrare il file su Google Drive e PC.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = dialogPassword,
                        onValueChange = { dialogPassword = it },
                        label = { Text("Password file") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = dialogPassword.isNotBlank(),
                    onClick = {
                        val mode = passwordDialogMode
                        val chars = dialogPassword.toCharArray()
                        passwordDialogMode = null
                        dialogPassword = ""
                        when (mode) {
                            "EXPORT" -> onExportDriveFile(chars)
                            "SYNC" -> onQuickSyncLinkedDrive(chars)
                            "IMPORT" -> onImportDriveFile(chars)
                        }
                    }
                ) { Text("CONFERMA", color = IronColors.CyanAccent) }
            },
            dismissButton = {
                TextButton(onClick = { passwordDialogMode = null }) { Text("Annulla") }
            }
        )
    }

    if (showChangeMasterDialog) {
        var oldPw by remember { mutableStateOf("") }
        var newPw by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showChangeMasterDialog = false },
            title = { Text("Cambia Master Password") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = oldPw,
                        onValueChange = { oldPw = it; err = null },
                        label = { Text("Password attuale") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation()
                    )
                    OutlinedTextField(
                        value = newPw,
                        onValueChange = { newPw = it; err = null },
                        label = { Text("Nuova Master Password (min 10)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation()
                    )
                    if (err != null) Text(err!!, color = IronColors.Crimson, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newPw.length < 10) {
                        err = "Minimo 10 caratteri"
                        return@TextButton
                    }
                    scope.launch {
                        val res = withContext(Dispatchers.Default) {
                            session.changeMasterPassword(oldPw.toCharArray(), newPw.toCharArray())
                        }
                        res.onSuccess {
                            showChangeMasterDialog = false
                            onShowMessage("Master Password aggiornata (DEK ri-incapsulata)")
                        }.onFailure { err = it.message }
                    }
                }) { Text("AGGIORNA", color = IronColors.CyanAccent) }
            },
            dismissButton = {
                TextButton(onClick = { showChangeMasterDialog = false }) { Text("Annulla") }
            }
        )
    }

    if (showTrashDialog) {
        AlertDialog(
            onDismissRequest = { showTrashDialog = false },
            title = { Text("Cestino (${trashEntries.size})") },
            text = {
                if (trashEntries.isEmpty()) {
                    Text("Il cestino è vuoto.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        trashEntries.forEach { item ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(item.title, modifier = Modifier.weight(1f))
                                TextButton(onClick = { onRestoreTrash(item.id) }) {
                                    Text("Ripristina")
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (trashEntries.isNotEmpty()) {
                    TextButton(onClick = { onEmptyTrash(); showTrashDialog = false }) {
                        Text("SVUOTA", color = IronColors.Crimson)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showTrashDialog = false }) { Text("Chiudi") }
            }
        )
    }
}

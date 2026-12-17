package com.ironkey.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.ironkey.app.data.VaultEntry
import com.ironkey.app.data.VaultSessionManager
import com.ironkey.app.security.KeystoreManager
import com.ironkey.app.ui.components.Iron3DButton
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
    availableFolders: List<String> = emptyList(),
    onShareToGoogleDrive: (CharArray, String?, Boolean) -> Unit,
    onExportToFolderPicker: (CharArray, String?, Boolean) -> Unit,
    onStartImportBackup: () -> Unit,
    onImportExcelOrCsv: () -> Unit,
    onRestoreTrash: (String) -> Unit,
    onEmptyTrash: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val config by session.preferences.configFlow.collectAsState(initial = null)
    val scope = rememberCoroutineScope()

    var passwordDialogMode by remember { mutableStateOf<String?>(null) }
    var dialogPassword by remember { mutableStateOf("") }
    var showDialogPassword by remember { mutableStateOf(true) }
    var selectedExportFolder by remember { mutableStateOf<String?>(null) }
    var exportAsHtml by remember { mutableStateOf(false) }
    var cachedDefaultMasterPw by remember { mutableStateOf("") }
    var showChangeMasterDialog by remember { mutableStateOf(false) }
    var showSetPinDialog by remember { mutableStateOf(false) }
    var showTrashDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        cachedDefaultMasterPw = withContext(Dispatchers.Default) {
            session.getUnlockedMasterPassword()
        }
    }

    fun openExportDialog(mode: String) {
        scope.launch {
            val defaultPw = withContext(Dispatchers.Default) {
                session.getUnlockedMasterPassword()
            }
            cachedDefaultMasterPw = defaultPw
            dialogPassword = defaultPw
            showDialogPassword = true
            selectedExportFolder = null
            passwordDialogMode = mode
        }
    }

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

        // 0. THEME SELECTOR (CHIARO / SCURO) WITH 3D BUTTONS
        IronCard(modifier = Modifier.fillMaxWidth(), borderColor = IronColors.CyanAccent) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (config?.darkTheme != false) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                        contentDescription = null,
                        tint = IronColors.CyanAccent
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Aspetto & Tema Interfaccia 3D", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    "Scegli tra la modalita Scuro Obsidian e la modalita Chiaro Ghiaccio con pulsanti 3D in rilievo.",
                    style = MaterialTheme.typography.bodySmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val isDark = config?.darkTheme ?: true
                    Iron3DButton(
                        text = "Tema Scuro",
                        icon = Icons.Rounded.DarkMode,
                        isPrimary = isDark,
                        onClick = {
                            scope.launch {
                                session.preferences.setDarkTheme(true)
                                onShowMessage("Tema Scuro attivato")
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    Iron3DButton(
                        text = "Tema Chiaro",
                        icon = Icons.Rounded.LightMode,
                        isPrimary = !isDark,
                        onClick = {
                            scope.launch {
                                session.preferences.setDarkTheme(false)
                                onShowMessage("Tema Chiaro attivato")
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 1. BACKUP ARCHIVIO: DUE PULSANTI 3D ("IMPORTA" E "ESPORTA")
        IronCard(modifier = Modifier.fillMaxWidth(), borderColor = IronColors.CyanAccent) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CloudSync, contentDescription = null, tint = IronColors.CyanAccent)
                    Spacer(Modifier.width(8.dp))
                    Text("Backup Archivio (Telefono & Google Drive)", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    "Importa subito un file .ironkey o .html navigando su Google Drive o sul telefono, oppure esporta il tuo archivio cifrato scegliendo la cartella di destinazione.",
                    style = MaterialTheme.typography.bodySmall
                )

                val lastSync = config?.lastSyncTimestamp ?: 0L
                if (lastSync > 0L) {
                    val fmt = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ITALY) }
                    Text(
                        "Ultimo backup: " + fmt.format(Date(lastSync)),
                        style = MaterialTheme.typography.labelMedium,
                        color = IronColors.Emerald
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Iron3DButton(
                        text = "Importa",
                        icon = Icons.Rounded.FolderOpen,
                        isPrimary = false,
                        accentColor = IronColors.CyanAccent,
                        onClick = onStartImportBackup,
                        modifier = Modifier.weight(1f)
                    )
                    Iron3DButton(
                        text = "Esporta",
                        icon = Icons.Rounded.DriveFolderUpload,
                        isPrimary = true,
                        accentColor = IronColors.CyanAccent,
                        onClick = {
                            exportAsHtml = false
                            openExportDialog("EXPORT_CHOICE")
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 2. IMPORTAZIONE DA EXCEL / PREFERITI
        IronCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.TableChart, contentDescription = null, tint = IronColors.Emerald)
                    Spacer(Modifier.width(8.dp))
                    Text("Importa da Excel / CSV / Preferiti", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    "Importa in blocco credenziali da Excel (.xlsx / .xls / .csv), archivi ZIP o segnalibri HTML (inclusi file 'preferiti' senza estensione).",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedButton(
                    onClick = onImportExcelOrCsv,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Rounded.UploadFile, contentDescription = null, tint = IronColors.Emerald)
                    Spacer(Modifier.width(8.dp))
                    Text("Sfoglia File Excel / CSV / Preferiti", color = IronColors.Emerald)
                }
            }
        }

        // 3. AUTOFILL ANDROID & CHROME + QUICK TILE
        IronCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = IronColors.CyanAccent)
                    Spacer(Modifier.width(8.dp))
                    Text("Compilazione Automatica (Android & Chrome)", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    "Scegli tra IronKey e Google nelle impostazioni di sistema Android, oppure apri direttamente le impostazioni di Chrome per abilitare l'uso del servizio di compilazione automatica.",
                    style = MaterialTheme.typography.bodySmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE).apply {
                                data = Uri.parse("package:${activity.packageName}")
                            }
                            runCatching { activity.startActivity(intent) }
                                .onFailure { onShowMessage("Apri Impostazioni > Password e account > Compilazione automatica") }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Autofill Android", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            val chromeIntent = Intent(Intent.ACTION_VIEW, Uri.parse("chrome://settings/autofill")).apply {
                                setPackage("com.android.chrome")
                            }
                            val fallbackIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.parse("package:com.android.chrome")
                            }
                            runCatching { activity.startActivity(chromeIntent) }
                                .recoverCatching { activity.startActivity(fallbackIntent) }
                                .onFailure { onShowMessage("Apri Chrome > Impostazioni > Gestore delle password") }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Apri Chrome", color = IronColors.CyanAccent, maxLines = 1)
                    }
                }
            }
        }

        // 4. SICUREZZA, PIN RAPIDO & BACKUP AUTOMATICO
        IronCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Sicurezza & Backup Automatico", style = MaterialTheme.typography.titleMedium)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("PIN Rapido (6 cifre)", style = MaterialTheme.typography.bodyMedium)
                        Text("Sblocco veloce alternativo alla Master Password", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = config?.pinEnabled == true,
                        onCheckedChange = { enabled ->
                            if (enabled) {
                                showSetPinDialog = true
                            } else {
                                scope.launch {
                                    session.preferences.clearPinSlot()
                                    onShowMessage("PIN rapido disattivato")
                                }
                            }
                        }
                    )
                }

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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Backup Automatico Locale", style = MaterialTheme.typography.bodyMedium)
                        Text("Aggiorna Download/ironkey_autobackup.ironkey a ogni modifica", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = config?.autoBackupEnabled == true,
                        onCheckedChange = { enabled ->
                            scope.launch {
                                session.preferences.setAutoBackupEnabled(enabled)
                                if (enabled) {
                                    withContext(Dispatchers.IO) {
                                        runCatching { session.triggerSilentAutoBackupIfEnabled() }
                                    }
                                    onShowMessage("Backup automatico attivo in Download/ironkey_autobackup.ironkey")
                                } else {
                                    onShowMessage("Backup automatico disattivato")
                                }
                            }
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Chiedi sempre password all'importazione", style = MaterialTheme.typography.bodyMedium)
                        Text("Richiede conferma manuale della password anche sul tuo telefono", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = config?.requirePasswordOnImport == true,
                        onCheckedChange = { enabled ->
                            scope.launch {
                                session.preferences.setRequirePasswordOnImport(enabled)
                                onShowMessage(
                                    if (enabled) "Password richiesta a ogni importazione"
                                    else "Sblocco automatico importazione con Master Password attivo"
                                )
                            }
                        }
                    )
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

    if (passwordDialogMode != null) {
        AlertDialog(
            onDismissRequest = {
                passwordDialogMode = null
                dialogPassword = ""
            },
            title = { Text("Esporta Backup Cifrato") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Formato del file:", style = MaterialTheme.typography.labelMedium, color = IronColors.CyanAccent)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !exportAsHtml,
                            onClick = { exportAsHtml = false },
                            label = { Text(".ironkey (Drive/App)") },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = exportAsHtml,
                            onClick = { exportAsHtml = true },
                            label = { Text(".html (Solo PC)") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text(
                        if (!exportAsHtml) {
                            "Consigliato per Google Drive: file cifrato .ironkey che si importa con un tocco senza mai aprire anteprime web."
                        } else {
                            "File auto-apribile per PC (Chrome / Edge offline). Su Google Drive non va aperto in anteprima ma importato da IronKey."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = IronColors.Steel
                    )

                    if (availableFolders.isNotEmpty()) {
                        Text("Cosa esportare:", style = MaterialTheme.typography.labelMedium, color = IronColors.CyanAccent)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = selectedExportFolder == null,
                                onClick = { selectedExportFolder = null },
                                label = { Text("Tutto il Vault") }
                            )
                            for (folder in availableFolders) {
                                FilterChip(
                                    selected = selectedExportFolder == folder,
                                    onClick = { selectedExportFolder = folder },
                                    label = { Text(folder) }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = dialogPassword,
                        onValueChange = { dialogPassword = it },
                        label = { Text("Password cifratura backup") },
                        singleLine = true,
                        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace),
                        visualTransformation = if (showDialogPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showDialogPassword = !showDialogPassword }) {
                                Icon(
                                    imageVector = if (showDialogPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (showDialogPassword) "Nascondi" else "Mostra",
                                    tint = IronColors.CyanAccent
                                )
                            }
                        }
                    )
                    if (cachedDefaultMasterPw.isNotEmpty() && dialogPassword != cachedDefaultMasterPw) {
                        TextButton(
                            onClick = { dialogPassword = cachedDefaultMasterPw },
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Text("Ripristina Master Password di IronKey", color = IronColors.CyanAccent)
                        }
                    }

                    HorizontalDivider(color = IronColors.TitaniumBorder)

                    Iron3DButton(
                        text = "Scegli Cartella (Telefono / Drive)",
                        icon = Icons.Rounded.DriveFolderUpload,
                        isPrimary = true,
                        accentColor = IronColors.CyanAccent,
                        onClick = {
                            if (dialogPassword.isBlank()) return@Iron3DButton
                            val chars = dialogPassword.toCharArray()
                            val folderFilter = selectedExportFolder
                            val asHtml = exportAsHtml
                            passwordDialogMode = null
                            dialogPassword = ""
                            onExportToFolderPicker(chars, folderFilter, asHtml)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Iron3DButton(
                        text = "Invia Copia a Google Drive",
                        icon = Icons.Rounded.CloudUpload,
                        isPrimary = false,
                        accentColor = IronColors.CyanAccent,
                        onClick = {
                            if (dialogPassword.isBlank()) return@Iron3DButton
                            val chars = dialogPassword.toCharArray()
                            val folderFilter = selectedExportFolder
                            val asHtml = exportAsHtml
                            passwordDialogMode = null
                            dialogPassword = ""
                            onShareToGoogleDrive(chars, folderFilter, asHtml)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = {
                    passwordDialogMode = null
                    dialogPassword = ""
                }) { Text("Annulla") }
            }
        )
    }

    if (showSetPinDialog) {
        var pin1 by remember { mutableStateOf("") }
        var pin2 by remember { mutableStateOf("") }
        var pinErr by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showSetPinDialog = false },
            title = { Text("Imposta PIN Rapido (6 cifre)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Scegli un PIN numerico a 6 cifre per sbloccare rapidamente IronKey:",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = pin1,
                        onValueChange = { pin1 = it.filter { c -> c.isDigit() }.take(6); pinErr = null },
                        label = { Text("PIN (6 cifre)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                    )
                    OutlinedTextField(
                        value = pin2,
                        onValueChange = { pin2 = it.filter { c -> c.isDigit() }.take(6); pinErr = null },
                        label = { Text("Conferma PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                    )
                    if (pinErr != null) {
                        Text(pinErr!!, color = IronColors.Crimson, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (pin1.length != 6) {
                        pinErr = "Il PIN deve contenere 6 cifre"
                        return@TextButton
                    }
                    if (pin1 != pin2) {
                        pinErr = "I due PIN non coincidono"
                        return@TextButton
                    }
                    scope.launch {
                        val res = withContext(Dispatchers.Default) {
                            session.setQuickPin(pin1.toCharArray())
                        }
                        res.onSuccess {
                            showSetPinDialog = false
                            onShowMessage("PIN rapido a 6 cifre attivato")
                        }.onFailure { pinErr = it.message }
                    }
                }) {
                    Text("ATTIVA PIN", color = IronColors.CyanAccent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSetPinDialog = false }) { Text("Annulla") }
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
                            cachedDefaultMasterPw = newPw
                            showChangeMasterDialog = false
                            onShowMessage("Master Password aggiornata")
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

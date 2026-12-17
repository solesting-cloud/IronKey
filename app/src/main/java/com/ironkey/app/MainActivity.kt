package com.ironkey.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import com.ironkey.app.data.EntryType
import com.ironkey.app.data.VaultCategoryStore
import com.ironkey.app.data.VaultEntry
import com.ironkey.app.data.VaultState
import com.ironkey.app.security.BackupManager
import com.ironkey.app.security.CryptoEngine
import com.ironkey.app.service.IronKeyQuickTileService
import com.ironkey.app.ui.components.BuiltInFilePickerDialog
import com.ironkey.app.ui.components.PickerFilterMode
import com.ironkey.app.ui.screens.*
import com.ironkey.app.ui.theme.IronColors
import com.ironkey.app.ui.theme.IronKeyTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )

        val app = application as IronKeyApp
        captureIncomingIntent(intent, app)

        setContent {
            val themeCfg by app.session.preferences.configFlow.collectAsState(initial = null)
            val isDark = themeCfg?.darkTheme ?: true
            IronKeyTheme(darkTheme = isDark) {
                IronKeyRoot(activity = this, app = app, isDarkTheme = isDark)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureIncomingIntent(intent, application as IronKeyApp)
    }

    private fun captureIncomingIntent(intent: Intent?, app: IronKeyApp) {
        if (intent == null) return
        if (intent.action == IronKeyQuickTileService.ACTION_OPEN_IRONKEY_QUICK) {
            app.session.requestOpenGenerator()
            return
        }
        val uri: Uri? = when (intent.action) {
            Intent.ACTION_SEND -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                } ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            }
            Intent.ACTION_VIEW -> {
                intent.data ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            }
            else -> null
        }
        if (uri != null) {
            app.session.setIncomingImportUri(uri)
        }
    }
}

private enum class MainTab(val label: String) {
    VAULT("Vault"),
    AUTH_2FA("2FA"),
    GENERATOR("Genera"),
    AUDIT("Audit"),
    SETTINGS("Opzioni")
}

private sealed class ActiveScreen {
    data object Tabs : ActiveScreen()
    data class Detail(val entryId: String) : ActiveScreen()
    data class Editor(val entry: VaultEntry?) : ActiveScreen()
    data class QrScanner(val returnToEditor: Boolean) : ActiveScreen()
}

@Composable
private fun IronKeyRoot(activity: FragmentActivity, app: IronKeyApp, isDarkTheme: Boolean) {
    val session = app.session
    val categoryStore = remember { VaultCategoryStore(activity) }
    val customFolders by categoryStore.customFoldersFlow.collectAsState(initial = emptySet())
    val deletedFolders by categoryStore.deletedFoldersFlow.collectAsState(initial = emptySet())
    val activeFolder by categoryStore.activeFolderFlow.collectAsState(initial = "Tutte")
    val vaultState by session.state.collectAsState()
    val config by session.preferences.configFlow.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var busyMessage by remember { mutableStateOf<String?>(null) }
    var activeBusyJob by remember { mutableStateOf<Job?>(null) }
    var statusDialogTitle by remember { mutableStateOf<String?>(null) }
    var statusDialogBody by remember { mutableStateOf<String?>(null) }
    var builtInPickerMode by remember { mutableStateOf<PickerFilterMode?>(null) }
    var pendingExternalPickerMode by remember { mutableStateOf<PickerFilterMode?>(null) }
    var pendingLocalExportFolder by remember { mutableStateOf<String?>(null) }
    var pendingLocalExportAsHtml by remember { mutableStateOf(false) }

    var pendingIncomingBackupBytes by remember { mutableStateOf<ByteArray?>(null) }
    var incomingBackupPassword by remember { mutableStateOf("") }
    var showIncomingBackupPw by remember { mutableStateOf(true) }

    fun showDialog(title: String, body: String) {
        statusDialogTitle = title
        statusDialogBody = body
    }

    fun showMsg(msg: String) {
        scope.launch {
            runCatching { snackbarHostState.showSnackbar(msg) }
        }
    }

    fun filterEntriesByFolder(all: List<VaultEntry>, folderFilter: String?): List<VaultEntry> {
        if (folderFilter.isNullOrBlank()) return all
        return all.filter { it.category.trim().equals(folderFilter.trim(), ignoreCase = true) }
    }

    fun handleBackupImportUri(uri: Uri?) {
        if (uri == null) return
        busyMessage = "Lettura e decifratura backup..."
        activeBusyJob = scope.launch {
            try {
                val bytes = withTimeout(30_000L) {
                    withContext(Dispatchers.IO) {
                        BackupManager.readBytesFromUri(activity, uri)
                    }
                }
                if (!BackupManager.isIronKeyBackupBytes(bytes)) {
                    busyMessage = null
                    showDialog(
                        "File Non Riconosciuto",
                        "Il file selezionato non sembra un backup IronKey (.ironkey o ironkey_vault.html).\n\nSe vuoi importare un foglio Excel o CSV usa la sezione 'Importa da Excel / CSV / Preferiti'."
                    )
                    return@launch
                }

                val requireManualPw = session.preferences.getConfig().requirePasswordOnImport
                // 1) Try automatic decryption with current unlocked Master Password unless user requires manual password prompt
                val defaultMasterPw = if (!requireManualPw) {
                    withContext(Dispatchers.Default) { session.getUnlockedMasterPassword() }
                } else {
                    ""
                }
                if (defaultMasterPw.isNotBlank()) {
                    val pwChars = defaultMasterPw.toCharArray()
                    val autoRes = try {
                        withContext(Dispatchers.IO) {
                            BackupManager.importFromBytes(bytes, pwChars)
                        }
                    } finally {
                        CryptoEngine.wipe(pwChars)
                    }
                    if (autoRes.isSuccess) {
                        val imported = autoRes.getOrThrow()
                        withContext(Dispatchers.IO) {
                            val activeDao = session.dao() ?: error("Vault bloccato")
                            activeDao.upsertAll(imported)
                            runCatching { session.triggerSilentAutoBackupIfEnabled() }
                        }
                        busyMessage = null
                        showDialog(
                            "Ripristino Completato",
                            "Importati ${imported.size} elementi nel tuo vault IronKey."
                        )
                        return@launch
                    }
                }

                // 2) Backup used a different password -> open native Kotlin password dialog (never browser!)
                busyMessage = null
                incomingBackupPassword = ""
                showIncomingBackupPw = true
                pendingIncomingBackupBytes = bytes
            } catch (_: TimeoutCancellationException) {
                busyMessage = null
                showDialog(
                    "Timeout Lettura File",
                    "Il file non ha risposto entro 30 secondi. Scaricalo nella cartella Download e riprova."
                )
            } catch (t: Throwable) {
                busyMessage = null
                showDialog("Errore Importazione", t.message ?: "Errore imprevisto durante la lettura del file")
            } finally {
                activeBusyJob = null
            }
        }
    }

    fun handleSpreadsheetImportUri(uri: Uri?) {
        if (uri == null) return
        busyMessage = "Lettura foglio Excel / CSV..."
        activeBusyJob = scope.launch {
            try {
                val res = withTimeout(30_000L) {
                    withContext(Dispatchers.IO) {
                        BackupManager.importSpreadsheetFromUri(activity, uri)
                    }
                }
                res.onSuccess { imported ->
                    withContext(Dispatchers.IO) {
                        val activeDao = session.dao() ?: error("Vault bloccato")
                        activeDao.upsertAll(imported)
                        runCatching { session.triggerSilentAutoBackupIfEnabled() }
                    }
                    busyMessage = null
                    showDialog(
                        "Importazione Completata",
                        "Importate ${imported.size} credenziali nel vault (categoria Excel).\n\nPer sicurezza, elimina il vecchio file non cifrato dal telefono o da Drive."
                    )
                }.onFailure { err ->
                    busyMessage = null
                    showDialog(
                        "Impossibile Leggere il File",
                        err.message ?: "Formato file non riconosciuto."
                    )
                }
            } catch (_: TimeoutCancellationException) {
                busyMessage = null
                showDialog(
                    "Lettura File Bloccata (Timeout)",
                    "Il file selezionato non ha risposto entro 30 secondi.\n\nScaricalo nella cartella Download del telefono e riprova."
                )
            } catch (t: Throwable) {
                busyMessage = null
                showDialog(
                    "Errore Importazione",
                    t.message ?: "Errore durante il salvataggio nel database."
                )
            } finally {
                activeBusyJob = null
            }
        }
    }

    // TOP-LEVEL external picker launcher: NEVER disposed when Google Drive / System Picker is open!
    val externalFilePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val mode = pendingExternalPickerMode ?: builtInPickerMode ?: PickerFilterMode.BACKUP
        pendingExternalPickerMode = null
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val pickedUri = result.data?.data
                ?: result.data?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            if (pickedUri != null) {
                builtInPickerMode = null
                if (mode == PickerFilterMode.BACKUP) {
                    handleBackupImportUri(pickedUri)
                } else {
                    handleSpreadsheetImportUri(pickedUri)
                }
            }
        }
    }

    fun launchExternalPicker(mode: PickerFilterMode, preferGoogleDrive: Boolean, allowAllTypes: Boolean = false): Boolean {
        session.suppressNextAutoLockOnce()
        pendingExternalPickerMode = mode

        val restrictToIronKeyMime = (mode == PickerFilterMode.BACKUP && !allowAllTypes)
        // Excludes text/html, images, videos, PDFs, and Office docs while keeping .ironkey selectable
        // even if Google Drive classifies a PC-uploaded .ironkey as octet-stream, json, or text/plain.
        val backupMimeTypes = arrayOf(
            "application/octet-stream",
            "application/json",
            "application/x-ironkey",
            "text/plain"
        )

        fun Intent.applyBackupFilter(): Intent {
            if (restrictToIronKeyMime) {
                putExtra(Intent.EXTRA_MIME_TYPES, backupMimeTypes)
            }
            return this
        }

        // Google Drive & Cloud pickers (both WITH and WITHOUT CATEGORY_OPENABLE)
        val driveGetContentPlain = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "*/*"
            setPackage("com.google.android.apps.docs")
            applyBackupFilter()
        }
        val drivePick = Intent(Intent.ACTION_PICK).apply {
            setPackage("com.google.android.apps.docs")
            if (restrictToIronKeyMime) {
                type = "application/octet-stream"
                putExtra(Intent.EXTRA_MIME_TYPES, backupMimeTypes)
            }
        }
        val googleDocsUi = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "*/*"
            addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(Intent.EXTRA_LOCAL_ONLY, false)
            setPackage("com.google.android.documentsui")
            applyBackupFilter()
        }
        val aospDocsUi = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "*/*"
            addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(Intent.EXTRA_LOCAL_ONLY, false)
            setPackage("com.android.documentsui")
            applyBackupFilter()
        }
        val genericOpenDoc = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "*/*"
            addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(Intent.EXTRA_LOCAL_ONLY, false)
            applyBackupFilter()
        }
        val genericGetContentOpenable = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "*/*"
            addCategory(Intent.CATEGORY_OPENABLE)
            applyBackupFilter()
        }
        // Crucial: NO CATEGORY_OPENABLE so Xiaomi, Samsung, Files by Google, Oppo, Huawei pickers match!
        val genericGetContentAny = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "*/*"
            applyBackupFilter()
        }
        val filesByGoogle = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "*/*"
            setPackage("com.google.android.apps.nbu.files")
            applyBackupFilter()
        }
        val xiaomiFiles = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "*/*"
            setPackage("com.mi.android.globalFileexplorer")
            applyBackupFilter()
        }
        val miuiFiles = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "*/*"
            setPackage("com.android.fileexplorer")
            applyBackupFilter()
        }
        val samsungFiles = Intent("com.sec.android.app.myfiles.PICK_DATA").apply {
            putExtra("CONTENT_TYPE", if (restrictToIronKeyMime) "application/octet-stream" else "*/*")
            setPackage("com.sec.android.app.myfiles")
        }

        val candidates = if (preferGoogleDrive) {
            listOf(
                drivePick,
                driveGetContentPlain,
                googleDocsUi,
                aospDocsUi,
                genericOpenDoc,
                genericGetContentOpenable,
                genericGetContentAny
            )
        } else {
            listOf(
                googleDocsUi,
                aospDocsUi,
                genericOpenDoc,
                filesByGoogle,
                xiaomiFiles,
                miuiFiles,
                samsungFiles,
                genericGetContentOpenable,
                genericGetContentAny
            )
        }

        for (intent in candidates) {
            val ok = runCatching {
                externalFilePickerLauncher.launch(intent)
            }.isSuccess
            if (ok) return true
        }

        pendingExternalPickerMode = null
        return false
    }

    val incomingUri by session.incomingImportUri.collectAsState()
    LaunchedEffect(vaultState, incomingUri) {
        if (vaultState == VaultState.UNLOCKED && incomingUri != null) {
            val uriToRead = session.consumeIncomingImportUri() ?: return@LaunchedEffect
            busyMessage = "Lettura file ricevuto..."
            activeBusyJob = scope.launch {
                try {
                    val bytes = withTimeout(30_000L) {
                        withContext(Dispatchers.IO) {
                            BackupManager.readBytesFromUri(activity, uriToRead)
                        }
                    }
                    if (BackupManager.isIronKeyBackupBytes(bytes)) {
                        val requireManualPw = session.preferences.getConfig().requirePasswordOnImport
                        val defaultPw = if (!requireManualPw) {
                            withContext(Dispatchers.Default) { session.getUnlockedMasterPassword() }
                        } else {
                            ""
                        }
                        if (defaultPw.isNotBlank()) {
                            val pwChars = defaultPw.toCharArray()
                            val autoRes = try {
                                withContext(Dispatchers.IO) {
                                    BackupManager.importFromBytes(bytes, pwChars)
                                }
                            } finally {
                                CryptoEngine.wipe(pwChars)
                            }
                            if (autoRes.isSuccess) {
                                val imported = autoRes.getOrThrow()
                                withContext(Dispatchers.IO) {
                                    val activeDao = session.dao() ?: error("Vault bloccato")
                                    activeDao.upsertAll(imported)
                                    runCatching { session.triggerSilentAutoBackupIfEnabled() }
                                }
                                busyMessage = null
                                showDialog(
                                    "Ripristino Completato",
                                    "Importati ${imported.size} elementi dal backup nel tuo vault."
                                )
                                return@launch
                            }
                        }
                        busyMessage = null
                        incomingBackupPassword = ""
                        showIncomingBackupPw = true
                        pendingIncomingBackupBytes = bytes
                    } else {
                        val res = withContext(Dispatchers.IO) {
                            BackupManager.importSpreadsheetFromBytes(bytes)
                        }
                        res.onSuccess { imported ->
                            withContext(Dispatchers.IO) {
                                val activeDao = session.dao() ?: error("Vault bloccato")
                                activeDao.upsertAll(imported)
                                runCatching { session.triggerSilentAutoBackupIfEnabled() }
                            }
                            busyMessage = null
                            showDialog(
                                "Importazione Completata",
                                "Importate ${imported.size} credenziali nel tuo vault."
                            )
                        }.onFailure { err ->
                            busyMessage = null
                            showDialog(
                                "Impossibile Importare il File",
                                err.message ?: "Formato file non riconosciuto."
                            )
                        }
                    }
                } catch (_: TimeoutCancellationException) {
                    busyMessage = null
                    showDialog(
                        "Timeout Lettura File",
                        "Google Drive non ha risposto entro 30 secondi."
                    )
                } catch (t: Throwable) {
                    busyMessage = null
                    showDialog(
                        "Errore Lettura File Ricevuto",
                        t.message ?: "Impossibile leggere il file inviato."
                    )
                } finally {
                    activeBusyJob = null
                }
            }
        }
    }

    fun finishLocalExportToUri(uri: Uri?) {
        val pw = session.consumeSafPassword()
        val folderFilter = pendingLocalExportFolder
        val asHtml = pendingLocalExportAsHtml
        pendingLocalExportFolder = null
        if (uri != null && pw != null) {
            busyMessage = "Cifratura e salvataggio backup..."
            activeBusyJob = scope.launch {
                try {
                    val res = withContext(Dispatchers.IO) {
                        val activeDao = session.dao() ?: error("Vault bloccato")
                        val filtered = filterEntriesByFolder(activeDao.getAllActiveEntries(), folderFilter)
                        BackupManager.exportToUri(activity, uri, filtered, pw, asHtml = asHtml)
                    }
                    busyMessage = null
                    res.onSuccess { count ->
                        session.preferences.updateLastSyncTimestamp()
                        val extLabel = if (asHtml) "ironkey_vault.html" else "ironkey_backup.ironkey"
                        showDialog(
                            "Esportazione Completata",
                            "Salvati $count elementi nel file cifrato ($extLabel)."
                        )
                    }.onFailure { err ->
                        showDialog(
                            "Errore Salvataggio",
                            err.message ?: "Impossibile scrivere nella cartella scelta. Usa 'Invia Copia a Google Drive'."
                        )
                    }
                } catch (t: Throwable) {
                    busyMessage = null
                    showDialog("Errore Salvataggio", t.message ?: "Errore imprevisto")
                } finally {
                    CryptoEngine.wipe(pw)
                    activeBusyJob = null
                }
            }
        } else {
            CryptoEngine.wipe(pw)
        }
    }

    val localExportIronKeyLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri: Uri? -> finishLocalExportToUri(uri) }

    val localExportHtmlLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/html")
    ) { uri: Uri? -> finishLocalExportToUri(uri) }

    LaunchedEffect(Unit) {
        session.refreshInitialState()
    }

    when (vaultState) {
        VaultState.LOADING -> {
            Surface(modifier = Modifier.fillMaxSize(), color = IronColors.Obsidian) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = IronColors.CyanAccent)
                }
            }
        }

        VaultState.UNINITIALIZED -> {
            Surface(modifier = Modifier.fillMaxSize(), color = IronColors.Obsidian) {
                OnboardingScreen(session = session)
            }
        }

        VaultState.LOCKED -> {
            Surface(modifier = Modifier.fillMaxSize(), color = IronColors.Obsidian) {
                LockScreen(activity = activity, session = session)
            }
        }

        VaultState.UNLOCKED -> {
            val dao = session.dao() ?: return
            val entries by dao.observeActiveEntries().collectAsState(initial = emptyList())
            val trashEntries by dao.observeTrashEntries().collectAsState(initial = emptyList())
            val totpEntries by dao.observeTotpEntries().collectAsState(initial = emptyList())

            var currentTab by remember { mutableStateOf(MainTab.VAULT) }
            var activeScreen by remember { mutableStateOf<ActiveScreen>(ActiveScreen.Tabs) }
            var editingEntryBuffer by remember { mutableStateOf<VaultEntry?>(null) }
            var scannedTotpSecret by remember { mutableStateOf<String?>(null) }
            var scannedTotpIssuer by remember { mutableStateOf<String?>(null) }

            val openGenFlag by session.openGeneratorOnStart.collectAsState()
            LaunchedEffect(openGenFlag) {
                if (openGenFlag && session.consumeOpenGenerator()) {
                    activeScreen = ActiveScreen.Tabs
                    currentTab = MainTab.GENERATOR
                }
            }

            val clipboardClearSec = config?.clipboardClearSeconds ?: 30
            val availableFolders = remember(customFolders, deletedFolders, entries) {
                val combined = linkedSetOf<String>()
                for (df in VaultCategoryStore.DEFAULT_FOLDERS) {
                    if (deletedFolders.none { it.equals(df, ignoreCase = true) }) {
                        combined.add(df)
                    }
                }
                for (cf in customFolders) {
                    val trimmed = cf.trim()
                    if (trimmed.isNotBlank() && deletedFolders.none { it.equals(trimmed, ignoreCase = true) }) {
                        combined.add(trimmed)
                    }
                }
                for (e in entries) {
                    val c = e.category.trim()
                    if (c.isNotBlank() && deletedFolders.none { it.equals(c, ignoreCase = true) }) {
                        combined.add(c)
                    }
                }
                if (combined.isEmpty()) combined.add("Generale")
                combined.toList()
            }

            Scaffold(
                containerColor = IronColors.Obsidian,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (activeScreen is ActiveScreen.Tabs) {
                        NavigationBar(containerColor = IronColors.Carbon) {
                            MainTab.entries.forEach { tab ->
                                val icon = when (tab) {
                                    MainTab.VAULT -> Icons.Rounded.Shield
                                    MainTab.AUTH_2FA -> Icons.Rounded.Pin
                                    MainTab.GENERATOR -> Icons.Rounded.AutoAwesome
                                    MainTab.AUDIT -> Icons.Rounded.HealthAndSafety
                                    MainTab.SETTINGS -> Icons.Rounded.Settings
                                }
                                NavigationBarItem(
                                    selected = currentTab == tab,
                                    onClick = { currentTab = tab },
                                    icon = { Icon(icon, contentDescription = tab.label) },
                                    label = { Text(tab.label) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = IronColors.CyanAccent,
                                        selectedTextColor = IronColors.CyanAccent,
                                        indicatorColor = IronColors.CyanDim,
                                        unselectedIconColor = IronColors.Steel,
                                        unselectedTextColor = IronColors.Steel
                                    )
                                )
                            }
                        }
                    }
                }
            ) { padding ->
                Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                    when (val screen = activeScreen) {
                        is ActiveScreen.Tabs -> {
                            when (currentTab) {
                                MainTab.VAULT -> VaultListScreen(
                                    entries = entries,
                                    isDarkTheme = isDarkTheme,
                                    onToggleTheme = { dark ->
                                        scope.launch(Dispatchers.IO) {
                                            session.preferences.setDarkTheme(dark)
                                        }
                                    },
                                    availableFolders = availableFolders,
                                    selectedFolder = activeFolder,
                                    onSelectFolder = { folderName ->
                                        scope.launch(Dispatchers.IO) {
                                            categoryStore.setActiveFolder(folderName)
                                        }
                                    },
                                    onCreateFolder = { folderName ->
                                        scope.launch(Dispatchers.IO) {
                                            categoryStore.createFolder(folderName)
                                        }
                                    },
                                    onRenameFolder = { oldName, newName ->
                                        scope.launch(Dispatchers.IO) {
                                            val updatedName = categoryStore.renameFolder(oldName, newName) ?: return@launch
                                            val currentAll = dao.getAllActiveEntries()
                                            val now = System.currentTimeMillis()
                                            val moved = currentAll.filter {
                                                it.category.trim().equals(oldName.trim(), ignoreCase = true)
                                            }.map {
                                                it.copy(category = updatedName, updatedAt = now)
                                            }
                                            if (moved.isNotEmpty()) {
                                                runCatching {
                                                    dao.upsertAll(moved)
                                                    session.triggerSilentAutoBackupIfEnabled()
                                                }
                                            }
                                        }
                                    },
                                    onDeleteFolder = { folderName ->
                                        scope.launch(Dispatchers.IO) {
                                            categoryStore.deleteFolder(folderName)
                                            val currentAll = dao.getAllActiveEntries()
                                            val now = System.currentTimeMillis()
                                            val reassigned = currentAll.filter {
                                                it.category.trim().equals(folderName.trim(), ignoreCase = true)
                                            }.map {
                                                it.copy(category = "Generale", updatedAt = now)
                                            }
                                            if (reassigned.isNotEmpty()) {
                                                runCatching {
                                                    dao.upsertAll(reassigned)
                                                    session.triggerSilentAutoBackupIfEnabled()
                                                }
                                            }
                                        }
                                    },
                                    onAssignEntryFolder = { entry, targetFolder ->
                                        scope.launch(Dispatchers.IO) {
                                            runCatching {
                                                dao.upsert(
                                                    entry.copy(
                                                        category = targetFolder,
                                                        updatedAt = System.currentTimeMillis()
                                                    )
                                                )
                                                categoryStore.setActiveFolder(targetFolder)
                                                session.triggerSilentAutoBackupIfEnabled()
                                            }
                                        }
                                    },
                                    clipboardClearSeconds = clipboardClearSec,
                                    onSelectEntry = { activeScreen = ActiveScreen.Detail(it.id) },
                                    onAddNew = {
                                        editingEntryBuffer = null
                                        activeScreen = ActiveScreen.Editor(null)
                                    },
                                    onLockNow = { session.lock() },
                                    onShowMessage = ::showMsg
                                )

                                MainTab.AUTH_2FA -> AuthenticatorScreen(
                                    totpEntries = totpEntries,
                                    clipboardClearSeconds = clipboardClearSec,
                                    onQuickScanNewTotp = {
                                        activeScreen = ActiveScreen.QrScanner(returnToEditor = false)
                                    },
                                    onShowMessage = ::showMsg
                                )

                                MainTab.GENERATOR -> GeneratorScreen(
                                    clipboardClearSeconds = clipboardClearSec,
                                    onShowMessage = ::showMsg
                                )

                                MainTab.AUDIT -> AuditScreen(
                                    entries = entries,
                                    onSelectEntry = { activeScreen = ActiveScreen.Detail(it.id) }
                                )

                                MainTab.SETTINGS -> SettingsScreen(
                                    activity = activity,
                                    session = session,
                                    trashEntries = trashEntries,
                                    availableFolders = availableFolders,
                                    onShareToGoogleDrive = { pw, folderFilter, asHtml ->
                                        busyMessage = if (asHtml) "Creazione ironkey_vault.html..." else "Creazione ironkey_backup.ironkey..."
                                        activeBusyJob = scope.launch {
                                            try {
                                                val fileRes = withContext(Dispatchers.IO) {
                                                    val activeDao = session.dao() ?: error("Vault bloccato")
                                                    val filtered = filterEntriesByFolder(activeDao.getAllActiveEntries(), folderFilter)
                                                    BackupManager.exportToCacheFile(activity, filtered, pw, asHtml = asHtml)
                                                }
                                                busyMessage = null
                                                fileRes.onSuccess { cacheFile ->
                                                    session.preferences.updateLastSyncTimestamp()
                                                    session.suppressNextAutoLockOnce()
                                                    val contentUri = FileProvider.getUriForFile(
                                                        activity,
                                                        "${activity.packageName}.fileprovider",
                                                        cacheFile
                                                    )
                                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                                        type = if (asHtml) "text/html" else "application/octet-stream"
                                                        putExtra(Intent.EXTRA_STREAM, contentUri)
                                                        putExtra(Intent.EXTRA_SUBJECT, cacheFile.name)
                                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                    }
                                                    activity.startActivity(
                                                        Intent.createChooser(
                                                            sendIntent,
                                                            "Scegli 'Salva su Drive' per caricare su Google Drive"
                                                        )
                                                    )
                                                }.onFailure { err ->
                                                    showDialog(
                                                        "Errore Preparazione File",
                                                        err.message ?: "Impossibile cifrare il backup."
                                                    )
                                                }
                                            } catch (t: Throwable) {
                                                busyMessage = null
                                                showDialog("Errore Google Drive", t.message ?: "Errore imprevisto")
                                            } finally {
                                                CryptoEngine.wipe(pw)
                                                activeBusyJob = null
                                            }
                                        }
                                    },
                                    onExportToFolderPicker = { pw, folderFilter, asHtml ->
                                        pendingLocalExportFolder = folderFilter
                                        pendingLocalExportAsHtml = asHtml
                                        session.prepareSafOperation(pw)
                                        val launched = runCatching {
                                            if (asHtml) {
                                                localExportHtmlLauncher.launch("ironkey_vault.html")
                                            } else {
                                                localExportIronKeyLauncher.launch("ironkey_backup.ironkey")
                                            }
                                        }.isSuccess
                                        if (!launched) {
                                            val fallbackPw = session.consumeSafPassword()
                                            pendingLocalExportFolder = null
                                            if (fallbackPw != null) {
                                                busyMessage = "Salvataggio in Download..."
                                                activeBusyJob = scope.launch {
                                                    try {
                                                        val res = withContext(Dispatchers.IO) {
                                                            val activeDao = session.dao() ?: error("Vault bloccato")
                                                            val filtered = filterEntriesByFolder(activeDao.getAllActiveEntries(), folderFilter)
                                                            BackupManager.exportToDownloads(activity, filtered, fallbackPw, asHtml = asHtml)
                                                        }
                                                        busyMessage = null
                                                        res.onSuccess { savedPath ->
                                                            session.preferences.updateLastSyncTimestamp()
                                                            showDialog(
                                                                "Salvato nella cartella Download",
                                                                "Backup salvato in:\n\n$savedPath"
                                                            )
                                                        }.onFailure { err ->
                                                            showDialog(
                                                                "Errore Salvataggio",
                                                                err.message ?: "Impossibile salvare il file."
                                                            )
                                                        }
                                                    } finally {
                                                        CryptoEngine.wipe(fallbackPw)
                                                        activeBusyJob = null
                                                    }
                                                }
                                            }
                                        }
                                    },
                                    onStartImportBackup = {
                                        builtInPickerMode = PickerFilterMode.BACKUP
                                    },
                                    onImportExcelOrCsv = {
                                        builtInPickerMode = PickerFilterMode.SPREADSHEET
                                    },
                                    onRestoreTrash = { id ->
                                        scope.launch(Dispatchers.IO) {
                                            runCatching { dao.restoreFromTrash(id) }
                                        }
                                        showMsg("Elemento ripristinato")
                                    },
                                    onEmptyTrash = {
                                        scope.launch(Dispatchers.IO) {
                                            runCatching { dao.emptyTrash() }
                                        }
                                        showMsg("Cestino svuotato")
                                    },
                                    onShowMessage = ::showMsg
                                )
                            }
                        }

                        is ActiveScreen.Detail -> {
                            val entry = entries.find { it.id == screen.entryId }
                            if (entry == null) {
                                activeScreen = ActiveScreen.Tabs
                            } else {
                                EntryDetailScreen(
                                    entry = entry,
                                    clipboardClearSeconds = clipboardClearSec,
                                    onBack = { activeScreen = ActiveScreen.Tabs },
                                    onEdit = {
                                        editingEntryBuffer = entry
                                        activeScreen = ActiveScreen.Editor(entry)
                                    },
                                    onDuplicate = { source ->
                                        val now = System.currentTimeMillis()
                                        val copyEntry = source.copy(
                                            id = java.util.UUID.randomUUID().toString(),
                                            title = source.title + " (Copia)",
                                            createdAt = now,
                                            updatedAt = now
                                        )
                                        scope.launch(Dispatchers.IO) {
                                            runCatching {
                                                dao.upsert(copyEntry)
                                                session.triggerSilentAutoBackupIfEnabled()
                                            }
                                        }
                                        activeScreen = ActiveScreen.Tabs
                                        showMsg("Voce duplicata")
                                    },
                                    onToggleFavorite = {
                                        scope.launch(Dispatchers.IO) {
                                            runCatching { dao.upsert(entry.copy(isFavorite = !entry.isFavorite)) }
                                        }
                                    },
                                    onMoveToTrash = {
                                        scope.launch(Dispatchers.IO) {
                                            runCatching { dao.moveToTrash(entry.id) }
                                        }
                                        activeScreen = ActiveScreen.Tabs
                                        showMsg("Spostato nel cestino")
                                    },
                                    onShowMessage = ::showMsg
                                )
                            }
                        }

                        is ActiveScreen.Editor -> {
                            EntryEditorScreen(
                                existing = screen.entry,
                                availableFolders = availableFolders,
                                preferredDefaultFolder = activeFolder,
                                onCreateFolder = { folderName ->
                                    scope.launch(Dispatchers.IO) {
                                        categoryStore.createFolder(folderName)
                                    }
                                },
                                scannedTotpSecret = scannedTotpSecret,
                                scannedTotpIssuer = scannedTotpIssuer,
                                onClearScannedTotp = {
                                    scannedTotpSecret = null
                                    scannedTotpIssuer = null
                                },
                                onOpenQrScanner = {
                                    activeScreen = ActiveScreen.QrScanner(returnToEditor = true)
                                },
                                onSave = { saved ->
                                    val savedCat = saved.category.trim().ifBlank { "Generale" }
                                    scope.launch(Dispatchers.IO) {
                                        runCatching {
                                            dao.upsert(saved)
                                            categoryStore.setActiveFolder(savedCat)
                                            session.triggerSilentAutoBackupIfEnabled()
                                        }
                                    }
                                    activeScreen = ActiveScreen.Tabs
                                    showMsg("Salvato in '$savedCat'")
                                },
                                onCancel = { activeScreen = ActiveScreen.Tabs }
                            )
                        }

                        is ActiveScreen.QrScanner -> {
                            QrScannerScreen(
                                onTotpScanned = { totp ->
                                    if (screen.returnToEditor) {
                                        scannedTotpSecret = totp.secret
                                        scannedTotpIssuer = totp.issuer
                                        activeScreen = ActiveScreen.Editor(editingEntryBuffer)
                                    } else {
                                        val newEntry = VaultEntry(
                                            type = EntryType.LOGIN.name,
                                            title = totp.issuer.ifBlank { totp.account.ifBlank { "Account 2FA" } },
                                            username = totp.account,
                                            totpSecret = totp.secret,
                                            totpIssuer = totp.issuer,
                                            category = "2FA"
                                        )
                                        scope.launch(Dispatchers.IO) {
                                            runCatching {
                                                dao.upsert(newEntry)
                                                session.triggerSilentAutoBackupIfEnabled()
                                            }
                                        }
                                        activeScreen = ActiveScreen.Tabs
                                        showMsg("Codice 2FA aggiunto: ${newEntry.title}")
                                    }
                                },
                                onClose = {
                                    activeScreen = if (screen.returnToEditor) {
                                        ActiveScreen.Editor(editingEntryBuffer)
                                    } else {
                                        ActiveScreen.Tabs
                                    }
                                }
                            )
                        }
                    }

                    // Native Kotlin password prompt ONLY if backup used a password different from current Master Password
                    val incomingBytes = pendingIncomingBackupBytes
                    if (incomingBytes != null) {
                        AlertDialog(
                            onDismissRequest = {
                                pendingIncomingBackupBytes = null
                                incomingBackupPassword = ""
                            },
                            title = { Text("Password del Backup IronKey") },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        "Inserisci la password del backup IronKey per decifrare e importare le credenziali nel vault:",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    OutlinedTextField(
                                        value = incomingBackupPassword,
                                        onValueChange = { incomingBackupPassword = it },
                                        label = { Text("Password backup") },
                                        singleLine = true,
                                        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace),
                                        visualTransformation = if (showIncomingBackupPw) VisualTransformation.None else PasswordVisualTransformation(),
                                        trailingIcon = {
                                            IconButton(onClick = { showIncomingBackupPw = !showIncomingBackupPw }) {
                                                Icon(
                                                    imageVector = if (showIncomingBackupPw) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                    contentDescription = "Mostra/Nascondi",
                                                    tint = IronColors.CyanAccent
                                                )
                                            }
                                        }
                                    )
                                }
                            },
                            confirmButton = {
                                TextButton(
                                    enabled = incomingBackupPassword.isNotBlank(),
                                    onClick = {
                                        val pwChars = incomingBackupPassword.toCharArray()
                                        val bytesCopy = incomingBytes
                                        pendingIncomingBackupBytes = null
                                        incomingBackupPassword = ""
                                        busyMessage = "Decifratura backup..."
                                        activeBusyJob = scope.launch {
                                            try {
                                                val res = withContext(Dispatchers.IO) {
                                                    BackupManager.importFromBytes(bytesCopy, pwChars)
                                                }
                                                res.onSuccess { imported ->
                                                    withContext(Dispatchers.IO) {
                                                        val activeDao = session.dao() ?: error("Vault bloccato")
                                                        activeDao.upsertAll(imported)
                                                        runCatching { session.triggerSilentAutoBackupIfEnabled() }
                                                    }
                                                    busyMessage = null
                                                    showDialog(
                                                        "Ripristino Completato",
                                                        "Importati ${imported.size} elementi nel tuo vault IronKey."
                                                    )
                                                }.onFailure { err ->
                                                    busyMessage = null
                                                    incomingBackupPassword = ""
                                                    showIncomingBackupPw = true
                                                    pendingIncomingBackupBytes = bytesCopy
                                                    showDialog(
                                                        "Password Errata",
                                                        err.message ?: "Impossibile decifrare il backup. Riprova."
                                                    )
                                                }
                                            } finally {
                                                CryptoEngine.wipe(pwChars)
                                                activeBusyJob = null
                                            }
                                        }
                                    }
                                ) {
                                    Text("IMPORTA", color = IronColors.CyanAccent, fontWeight = FontWeight.Bold)
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = {
                                    pendingIncomingBackupBytes = null
                                    incomingBackupPassword = ""
                                }) {
                                    Text("Annulla")
                                }
                            }
                        )
                    }

                    val activePicker = builtInPickerMode
                    if (activePicker != null) {
                        BuiltInFilePickerDialog(
                            mode = activePicker,
                            onLaunchGoogleDrivePicker = { allowAll ->
                                launchExternalPicker(activePicker, preferGoogleDrive = true, allowAllTypes = allowAll)
                            },
                            onLaunchSystemPicker = { allowAll ->
                                launchExternalPicker(activePicker, preferGoogleDrive = false, allowAllTypes = allowAll)
                            },
                            onBeforeOpenExternalApp = {
                                session.suppressNextAutoLockOnce()
                            },
                            onFileSelected = { selectedUri ->
                                builtInPickerMode = null
                                if (activePicker == PickerFilterMode.BACKUP) {
                                    handleBackupImportUri(selectedUri)
                                } else {
                                    handleSpreadsheetImportUri(selectedUri)
                                }
                            },
                            onDismiss = {
                                builtInPickerMode = null
                            }
                        )
                    }

                    if (busyMessage != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.78f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(24.dp)
                            ) {
                                CircularProgressIndicator(color = IronColors.CyanAccent)
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    text = busyMessage!!,
                                    color = IronColors.Ivory,
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Spacer(Modifier.height(16.dp))
                                OutlinedButton(onClick = {
                                    activeBusyJob?.cancel()
                                    activeBusyJob = null
                                    busyMessage = null
                                }) {
                                    Text("Annulla", color = IronColors.Steel)
                                }
                            }
                        }
                    }

                    if (statusDialogTitle != null && statusDialogBody != null) {
                        AlertDialog(
                            onDismissRequest = {
                                statusDialogTitle = null
                                statusDialogBody = null
                            },
                            title = { Text(statusDialogTitle!!) },
                            text = { Text(statusDialogBody!!) },
                            confirmButton = {
                                TextButton(onClick = {
                                    statusDialogTitle = null
                                    statusDialogBody = null
                                }) {
                                    Text("OK", color = IronColors.CyanAccent)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

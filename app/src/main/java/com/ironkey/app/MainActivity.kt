package com.ironkey.app

import android.content.Intent
import android.net.Uri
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
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import com.ironkey.app.data.EntryType
import com.ironkey.app.data.VaultEntry
import com.ironkey.app.data.VaultState
import com.ironkey.app.security.BackupManager
import com.ironkey.app.security.CryptoEngine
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

        setContent {
            IronKeyTheme {
                IronKeyRoot(activity = this, app = app)
            }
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
private fun IronKeyRoot(activity: FragmentActivity, app: IronKeyApp) {
    val session = app.session
    val vaultState by session.state.collectAsState()
    val config by session.preferences.configFlow.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var busyMessage by remember { mutableStateOf<String?>(null) }
    var activeBusyJob by remember { mutableStateOf<Job?>(null) }
    var statusDialogTitle by remember { mutableStateOf<String?>(null) }
    var statusDialogBody by remember { mutableStateOf<String?>(null) }
    var builtInPickerMode by remember { mutableStateOf<PickerFilterMode?>(null) }

    fun showDialog(title: String, body: String) {
        statusDialogTitle = title
        statusDialogBody = body
    }

    fun showMsg(msg: String) {
        scope.launch {
            runCatching { snackbarHostState.showSnackbar(msg) }
        }
    }

    fun handleBackupImportUri(uri: Uri?) {
        val pw = session.consumeSafPassword()
        if (uri == null || pw == null) {
            CryptoEngine.wipe(pw)
            return
        }
        busyMessage = "Decifratura backup IronKey..."
        activeBusyJob = scope.launch {
            try {
                val res = withTimeout(25_000L) {
                    withContext(Dispatchers.IO) {
                        BackupManager.importFromUri(activity, uri, pw)
                    }
                }
                res.onSuccess { imported ->
                    withContext(Dispatchers.IO) {
                        val activeDao = session.dao() ?: error("Vault bloccato")
                        activeDao.upsertAll(imported)
                    }
                    busyMessage = null
                    showDialog(
                        "Ripristino Completato",
                        "Importati ${imported.size} elementi nel tuo vault IronKey."
                    )
                }.onFailure { err ->
                    busyMessage = null
                    showDialog(
                        "Errore Importazione Backup",
                        err.message ?: "Password errata o file non valido."
                    )
                }
            } catch (_: TimeoutCancellationException) {
                busyMessage = null
                showDialog(
                    "Timeout Lettura File",
                    "Il file non ha risposto entro 25 secondi. Scaricalo nella cartella Download del telefono e riprova."
                )
            } catch (t: Throwable) {
                busyMessage = null
                showDialog("Errore Importazione", t.message ?: "Errore imprevisto")
            } finally {
                CryptoEngine.wipe(pw)
                activeBusyJob = null
            }
        }
    }

    fun handleSpreadsheetImportUri(uri: Uri?) {
        if (uri == null) return
        busyMessage = "Lettura foglio Excel / CSV..."
        activeBusyJob = scope.launch {
            try {
                val res = withTimeout(25_000L) {
                    withContext(Dispatchers.IO) {
                        BackupManager.importSpreadsheetFromUri(activity, uri)
                    }
                }
                res.onSuccess { imported ->
                    withContext(Dispatchers.IO) {
                        val activeDao = session.dao() ?: error("Vault bloccato")
                        activeDao.upsertAll(imported)
                    }
                    busyMessage = null
                    showDialog(
                        "Importazione Excel Completata",
                        "Importate ${imported.size} password nel vault (categoria Excel).\n\nPer sicurezza, elimina il vecchio file Excel non cifrato dal telefono o da Drive."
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
                    "Il file selezionato non ha risposto entro 25 secondi.\n\nScaricalo nella cartella Download del telefono e riprova."
                )
            } catch (t: Throwable) {
                busyMessage = null
                showDialog(
                    "Errore Importazione Excel",
                    t.message ?: "Errore durante il salvataggio nel database."
                )
            } finally {
                activeBusyJob = null
            }
        }
    }

    val localExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/html")
    ) { uri: Uri? ->
        val pw = session.consumeSafPassword()
        if (uri != null && pw != null) {
            busyMessage = "Cifratura e salvataggio file..."
            activeBusyJob = scope.launch {
                try {
                    val res = withContext(Dispatchers.IO) {
                        val activeDao = session.dao() ?: error("Vault bloccato")
                        val all = activeDao.getAllActiveEntries()
                        BackupManager.exportToUri(activity, uri, all, pw)
                    }
                    busyMessage = null
                    res.onSuccess { count ->
                        session.preferences.updateLastSyncTimestamp()
                        showDialog(
                            "Esportazione Completata",
                            "Salvati $count elementi nel file auto-apribile ironkey_vault.html."
                        )
                    }.onFailure { err ->
                        showDialog(
                            "Errore Salvataggio Locale",
                            err.message ?: "Impossibile scrivere il file."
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

    val genericActivityResultLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        val mode = builtInPickerMode
        if (uri != null) {
            builtInPickerMode = null
            if (mode == PickerFilterMode.BACKUP) {
                handleBackupImportUri(uri)
            } else {
                handleSpreadsheetImportUri(uri)
            }
        } else {
            // User cancelled external picker -> wipe any pending backup password
            if (mode == PickerFilterMode.BACKUP) {
                CryptoEngine.wipe(session.consumeSafPassword())
            }
            builtInPickerMode = null
        }
    }

    fun launchSystemOrBuiltInPicker(mode: PickerFilterMode) {
        val getContentIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "*/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        val openDocIntent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "*/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }

        val pm = activity.packageManager
        val hasSystemHandler =
            getContentIntent.resolveActivity(pm) != null || openDocIntent.resolveActivity(pm) != null

        if (hasSystemHandler) {
            builtInPickerMode = mode
            val baseIntent = if (openDocIntent.resolveActivity(pm) != null) openDocIntent else getContentIntent
            val chooser = Intent.createChooser(baseIntent, mode.title)
            val launched = runCatching {
                genericActivityResultLauncher.launch(chooser)
            }.isSuccess
            if (!launched) {
                // System picker failed -> open IronKey's own built-in file browser
                builtInPickerMode = mode
            }
        } else {
            // No system picker on device (e.g. disabled DocumentsUI) -> open IronKey's built-in file browser!
            builtInPickerMode = mode
        }
    }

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

            val clipboardClearSec = config?.clipboardClearSeconds ?: 30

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
                                    onShareToGoogleDrive = { pw ->
                                        busyMessage = "Creazione ironkey_vault.html..."
                                        activeBusyJob = scope.launch {
                                            try {
                                                val fileRes = withContext(Dispatchers.IO) {
                                                    val activeDao = session.dao() ?: error("Vault bloccato")
                                                    val all = activeDao.getAllActiveEntries()
                                                    BackupManager.exportToCacheFile(activity, all, pw)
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
                                                        type = "text/html"
                                                        putExtra(Intent.EXTRA_STREAM, contentUri)
                                                        putExtra(Intent.EXTRA_SUBJECT, "ironkey_vault.html")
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
                                    onExportLocalFile = { pw ->
                                        session.prepareSafOperation(pw)
                                        val launched = runCatching {
                                            localExportLauncher.launch("ironkey_vault.html")
                                        }.isSuccess
                                        if (!launched) {
                                            val fallbackPw = session.consumeSafPassword()
                                            if (fallbackPw != null) {
                                                busyMessage = "Salvataggio in Download..."
                                                activeBusyJob = scope.launch {
                                                    try {
                                                        val res = withContext(Dispatchers.IO) {
                                                            val activeDao = session.dao() ?: error("Vault bloccato")
                                                            val all = activeDao.getAllActiveEntries()
                                                            BackupManager.exportToDownloads(activity, all, fallbackPw)
                                                        }
                                                        busyMessage = null
                                                        res.onSuccess { savedPath ->
                                                            session.preferences.updateLastSyncTimestamp()
                                                            showDialog(
                                                                "Salvato nella cartella Download",
                                                                "File auto-apribile salvato in:\n\n$savedPath"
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
                                    onImportIronKeyFile = { pw ->
                                        session.prepareSafOperation(pw)
                                        // Open IronKey's built-in file picker directly so it never fails on phones without DocumentsUI!
                                        builtInPickerMode = PickerFilterMode.BACKUP
                                    },
                                    onImportExcelOrCsv = {
                                        session.suppressNextAutoLockOnce()
                                        // Open IronKey's built-in file picker directly so it never fails on phones without DocumentsUI!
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
                                    scope.launch(Dispatchers.IO) {
                                        runCatching { dao.upsert(saved) }
                                    }
                                    activeScreen = ActiveScreen.Tabs
                                    showMsg("Salvato nel vault")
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
                                            runCatching { dao.upsert(newEntry) }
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

                    // Built-in In-App File Browser Dialog (works on all phones even without DocumentsUI)
                    val activePicker = builtInPickerMode
                    if (activePicker != null) {
                        BuiltInFilePickerDialog(
                            mode = activePicker,
                            onBeforeExternalPicker = {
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
                                if (activePicker == PickerFilterMode.BACKUP) {
                                    CryptoEngine.wipe(session.consumeSafPassword())
                                }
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

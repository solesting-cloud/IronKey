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
import androidx.fragment.app.FragmentActivity
import com.ironkey.app.data.EntryType
import com.ironkey.app.data.VaultEntry
import com.ironkey.app.data.VaultState
import com.ironkey.app.security.BackupManager
import com.ironkey.app.security.CryptoEngine
import com.ironkey.app.ui.screens.*
import com.ironkey.app.ui.theme.IronColors
import com.ironkey.app.ui.theme.IronKeyTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Prevent screenshots, screen recording, and recents thumbnail leak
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

    LaunchedEffect(Unit) {
        session.refreshInitialState()
    }

    fun showMsg(msg: String) {
        scope.launch { snackbarHostState.showSnackbar(msg) }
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
            var busyMessage by remember { mutableStateOf<String?>(null) }

            // SAF Export to Google Drive / Local Storage
            val exportLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("application/octet-stream")
            ) { uri: Uri? ->
                val pw = session.consumeSafPassword()
                if (uri != null && pw != null) {
                    runCatching {
                        activity.contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        )
                    }
                    busyMessage = "Cifratura e salvataggio su Drive..."
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            val activeDao = session.dao() ?: error("Vault bloccato")
                            val all = activeDao.getAllActiveEntries()
                            BackupManager.exportToUri(activity, uri, all, pw)
                        }
                        CryptoEngine.wipe(pw)
                        busyMessage = null
                        res.onSuccess { count ->
                            session.preferences.setLinkedSyncUri(uri.toString())
                            session.preferences.updateLastSyncTimestamp()
                            showMsg("Esportati $count elementi cifrati (.ironkey)")
                        }.onFailure {
                            showMsg("Errore export: ${it.message ?: "impossibile scrivere il file"}")
                        }
                    }
                } else {
                    CryptoEngine.wipe(pw)
                }
            }

            // SAF Import .ironkey
            val importLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri: Uri? ->
                val pw = session.consumeSafPassword()
                if (uri != null && pw != null) {
                    busyMessage = "Decifratura backup .ironkey..."
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            BackupManager.importFromUri(activity, uri, pw)
                        }
                        CryptoEngine.wipe(pw)
                        res.onSuccess { imported ->
                            withContext(Dispatchers.IO) {
                                session.dao()?.upsertAll(imported)
                            }
                            busyMessage = null
                            showMsg("Importati ${imported.size} elementi nel vault")
                        }.onFailure {
                            busyMessage = null
                            showMsg("Errore import (password errata?): ${it.message}")
                        }
                    }
                } else {
                    CryptoEngine.wipe(pw)
                }
            }

            // SAF Import Excel (.xlsx) or CSV (.csv)
            val excelLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri: Uri? ->
                if (uri != null) {
                    busyMessage = "Lettura foglio Excel / CSV..."
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            BackupManager.importSpreadsheetFromUri(activity, uri)
                        }
                        res.onSuccess { imported ->
                            withContext(Dispatchers.IO) {
                                session.dao()?.upsertAll(imported)
                            }
                            busyMessage = null
                            if (imported.isEmpty()) {
                                showMsg("Nessuna password trovata nel foglio selezionato")
                            } else {
                                showMsg("Importate ${imported.size} password! Ricorda di eliminare il file Excel non cifrato.")
                            }
                        }.onFailure {
                            busyMessage = null
                            showMsg("Errore importazione: ${it.message}")
                        }
                    }
                }
            }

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
                                    onExportDriveFile = { pw ->
                                        session.prepareSafOperation(pw)
                                        exportLauncher.launch("ironkey_vault.ironkey")
                                    },
                                    onQuickSyncLinkedDrive = { pw ->
                                        val linked = config?.linkedSyncUri
                                        if (linked.isNullOrBlank()) {
                                            session.prepareSafOperation(pw)
                                            exportLauncher.launch("ironkey_vault.ironkey")
                                        } else {
                                            busyMessage = "Aggiornamento file su Drive..."
                                            scope.launch {
                                                val res = withContext(Dispatchers.IO) {
                                                    val activeDao = session.dao() ?: error("Vault bloccato")
                                                    val all = activeDao.getAllActiveEntries()
                                                    BackupManager.exportToUri(activity, Uri.parse(linked), all, pw)
                                                }
                                                CryptoEngine.wipe(pw)
                                                busyMessage = null
                                                res.onSuccess { count ->
                                                    session.preferences.updateLastSyncTimestamp()
                                                    showMsg("File collegato aggiornato ($count elementi)")
                                                }.onFailure {
                                                    showMsg("Permesso scaduto sul file: usa 'Esporta .ironkey' per ricollegarlo")
                                                }
                                            }
                                        }
                                    },
                                    onImportDriveFile = { pw ->
                                        session.prepareSafOperation(pw)
                                        importLauncher.launch(arrayOf("*/*"))
                                    },
                                    onImportExcelOrCsv = {
                                        session.suppressNextAutoLockOnce()
                                        excelLauncher.launch(arrayOf("*/*"))
                                    },
                                    onRestoreTrash = { id ->
                                        scope.launch(Dispatchers.IO) { dao.restoreFromTrash(id) }
                                        showMsg("Elemento ripristinato")
                                    },
                                    onEmptyTrash = {
                                        scope.launch(Dispatchers.IO) { dao.emptyTrash() }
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
                                            dao.upsert(entry.copy(isFavorite = !entry.isFavorite))
                                        }
                                    },
                                    onMoveToTrash = {
                                        scope.launch(Dispatchers.IO) { dao.moveToTrash(entry.id) }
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
                                    scope.launch(Dispatchers.IO) { dao.upsert(saved) }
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
                                        scope.launch(Dispatchers.IO) { dao.upsert(newEntry) }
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

                    if (busyMessage != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.72f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = IronColors.CyanAccent)
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    text = busyMessage!!,
                                    color = IronColors.Ivory,
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

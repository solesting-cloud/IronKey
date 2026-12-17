package com.ironkey.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ironkey.app.BuildConfig
import com.ironkey.app.data.EntryType
import com.ironkey.app.data.ExpiryStatus
import com.ironkey.app.data.ExtraFieldsCodec
import com.ironkey.app.data.VaultEntry
import com.ironkey.app.security.ClipboardHelper
import com.ironkey.app.ui.components.IronCard
import com.ironkey.app.ui.components.IronStatPill
import com.ironkey.app.ui.theme.IronColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultListScreen(
    entries: List<VaultEntry>,
    isDarkTheme: Boolean = true,
    onToggleTheme: (Boolean) -> Unit = {},
    availableFolders: List<String> = emptyList(),
    selectedFolder: String = "Tutte",
    onSelectFolder: (String) -> Unit = {},
    onCreateFolder: (String) -> Unit = {},
    onRenameFolder: (String, String) -> Unit = { _, _ -> },
    onDeleteFolder: (String) -> Unit = {},
    onAssignEntryFolder: (VaultEntry, String) -> Unit = { _, _ -> },
    clipboardClearSeconds: Int,
    onSelectEntry: (VaultEntry) -> Unit,
    onAddNew: () -> Unit,
    onLockNow: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var selectedFolderFilter by remember {
        mutableStateOf(selectedFolder.trim().ifBlank { "Tutte" })
    }
    var didSyncInitialFolder by remember { mutableStateOf(false) }

    LaunchedEffect(selectedFolder) {
        if (!didSyncInitialFolder && selectedFolder.isNotBlank()) {
            didSyncInitialFolder = true
            selectedFolderFilter = selectedFolder.trim()
        }
    }

    fun chooseFolder(folder: String) {
        val cleaned = folder.trim().ifBlank { "Tutte" }
        selectedFolderFilter = cleaned
        onSelectFolder(cleaned)
    }

    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderInput by remember { mutableStateOf("") }
    var folderError by remember { mutableStateOf<String?>(null) }

    var folderToRename by remember { mutableStateOf<String?>(null) }
    var renameFolderInput by remember { mutableStateOf("") }
    var renameError by remember { mutableStateOf<String?>(null) }

    var folderToDelete by remember { mutableStateOf<String?>(null) }
    var entryToMoveFolder by remember { mutableStateOf<VaultEntry?>(null) }

    val folderTabs = remember(entries, availableFolders) {
        val list = mutableListOf("Tutte")
        for (f in availableFolders) {
            val trimmed = f.trim()
            if (trimmed.isNotBlank() && list.none { it.equals(trimmed, ignoreCase = true) }) {
                list.add(trimmed)
            }
        }
        for (e in entries) {
            val c = e.category.trim()
            if (c.isNotBlank() && list.none { it.equals(c, ignoreCase = true) }) {
                list.add(c)
            }
        }
        list
    }

    val filtered = remember(entries, query, selectedFolderFilter) {
        val q = query.trim().lowercase()
        val activeFolder = selectedFolderFilter.trim()
        entries.filter { e ->
            val matchesFolder = activeFolder == "Tutte" ||
                e.category.trim().equals(activeFolder, ignoreCase = true)
            val matchesQuery = q.isEmpty() ||
                e.title.lowercase().contains(q) ||
                e.username.lowercase().contains(q) ||
                e.url.lowercase().contains(q) ||
                e.category.lowercase().contains(q) ||
                e.notes.lowercase().contains(q)
            matchesFolder && matchesQuery
        }
    }

    val totpCount = remember(entries) { entries.count { it.totpSecret.isNotBlank() } }
    val favCount = remember(entries) { entries.count { it.isFavorite } }

    Scaffold(
        containerColor = IronColors.Obsidian,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = IronColors.Obsidian),
                title = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("IRONKEY", style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = IronColors.CyanDim
                            ) {
                                Text(
                                    text = "v${BuildConfig.VERSION_NAME}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = IronColors.CyanAccent,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            "${filtered.size} visibili · Cartella: $selectedFolderFilter",
                            style = MaterialTheme.typography.labelMedium,
                            color = IronColors.Steel
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { onToggleTheme(!isDarkTheme) }) {
                        Icon(
                            imageVector = if (isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            contentDescription = if (isDarkTheme) "Passa a Tema Chiaro" else "Passa a Tema Scuro",
                            tint = if (isDarkTheme) IronColors.Amber else IronColors.CyanAccent
                        )
                    }
                    IconButton(
                        onClick = {
                            newFolderInput = ""
                            folderError = null
                            showNewFolderDialog = true
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CreateNewFolder,
                            contentDescription = "Crea cartella",
                            tint = IronColors.CyanAccent
                        )
                    }
                    IconButton(onClick = onLockNow) {
                        Icon(Icons.Rounded.Lock, contentDescription = "Blocca vault", tint = IronColors.CyanAccent)
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAddNew,
                shape = RoundedCornerShape(16.dp),
                containerColor = IronColors.CyanAccent,
                contentColor = IronColors.Obsidian
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Aggiungi")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Quick summary strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IronStatPill(label = "Credenziali", value = entries.size.toString(), accent = IronColors.CyanAccent)
                IronStatPill(label = "Codici 2FA", value = totpCount.toString(), accent = IronColors.Emerald)
                IronStatPill(label = "Preferiti", value = favCount.toString(), accent = IronColors.Amber)
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Cerca account, sito, cartella...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = IronColors.CyanAccent) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Pulisci")
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (folder in folderTabs) {
                    val isSelected = folder.equals(selectedFolderFilter, ignoreCase = true)
                    FilterChip(
                        selected = isSelected,
                        onClick = { chooseFolder(folder) },
                        label = { Text(folder) },
                        shape = RoundedCornerShape(10.dp),
                        leadingIcon = {
                            Icon(
                                imageVector = if (folder == "Tutte") Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = IronColors.CyanDim,
                            selectedLabelColor = IronColors.CyanAccent,
                            selectedLeadingIconColor = IronColors.CyanAccent
                        )
                    )
                }
            }

            if (selectedFolderFilter != "Tutte") {
                val countInFolder = entries.count {
                    it.category.trim().equals(selectedFolderFilter.trim(), ignoreCase = true)
                }
                val canDeleteThisFolder = !selectedFolderFilter.equals("Generale", ignoreCase = true)
                Surface(
                    color = IronColors.Slate,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Cartella '$selectedFolderFilter' ($countInFolder)",
                            style = MaterialTheme.typography.bodySmall,
                            color = IronColors.Ivory,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                onClick = {
                                    folderToRename = selectedFolderFilter
                                    renameFolderInput = selectedFolderFilter
                                    renameError = null
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = null, tint = IronColors.CyanAccent, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Rinomina", color = IronColors.CyanAccent, style = MaterialTheme.typography.labelLarge)
                            }
                            if (canDeleteThisFolder) {
                                TextButton(
                                    onClick = { folderToDelete = selectedFolderFilter },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = IronColors.Crimson, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Elimina", color = IronColors.Crimson, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }
            }

            if (filtered.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = if (selectedFolderFilter == "Tutte") {
                                "Nessun elemento nel vault. Tocca + per aggiungere una credenziale."
                            } else {
                                "Nessuna credenziale nella cartella '$selectedFolderFilter'."
                            },
                            color = IronColors.Steel,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Button(
                            onClick = onAddNew,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Aggiungi in ${if (selectedFolderFilter == "Tutte") "Vault" else selectedFolderFilter}")
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 88.dp)
                ) {
                    items(filtered) { item ->
                        val iconTint = when (item.entryType()) {
                            EntryType.CARD -> IronColors.Emerald
                            EntryType.NOTE -> IronColors.VioletAccent
                            EntryType.IDENTITY -> IronColors.Amber
                            else -> IronColors.CyanAccent
                        }
                        IronCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onSelectEntry(item) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(iconTint.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = when (item.entryType()) {
                                            EntryType.CARD -> Icons.Rounded.CreditCard
                                            EntryType.NOTE -> Icons.Rounded.Description
                                            EntryType.IDENTITY -> Icons.Rounded.Badge
                                            else -> Icons.Rounded.Key
                                        },
                                        contentDescription = null,
                                        tint = iconTint,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (item.isFavorite) {
                                            Spacer(Modifier.width(6.dp))
                                            Icon(
                                                Icons.Rounded.Star,
                                                contentDescription = null,
                                                tint = IronColors.Amber,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    val sub = item.username.ifBlank { item.url.ifBlank { item.entryType().label } }
                                    val expCheck = if (item.cardExpiry.isNotBlank()) ExtraFieldsCodec.checkCardExpiry(item.cardExpiry) else null
                                    val expBadge = when (expCheck?.status) {
                                        ExpiryStatus.EXPIRED -> " · SCADUTA"
                                        ExpiryStatus.EXPIRING_SOON -> " · In scadenza"
                                        else -> ""
                                    }
                                    Text(
                                        text = "$sub · " + item.category.trim().ifBlank { "Generale" } + expBadge,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = when (expCheck?.status) {
                                            ExpiryStatus.EXPIRED -> IronColors.Crimson
                                            ExpiryStatus.EXPIRING_SOON -> IronColors.Amber
                                            else -> IronColors.Steel
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                IconButton(onClick = { entryToMoveFolder = item }) {
                                    Icon(
                                        imageVector = Icons.Rounded.DriveFileMove,
                                        contentDescription = "Sposta in cartella",
                                        tint = IronColors.Steel
                                    )
                                }

                                if (item.password.isNotEmpty()) {
                                    IconButton(
                                        onClick = {
                                            ClipboardHelper.copySensitive(
                                                context = context,
                                                label = "Password",
                                                value = item.password,
                                                clearAfterSeconds = clipboardClearSeconds
                                            )
                                            onShowMessage("Password copiata (auto-pulizia ${clipboardClearSeconds}s)")
                                        }
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copia password", tint = IronColors.CyanAccent)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("Crea Nuova Cartella") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "La nuova cartella resterà salvata e disponibile per filtrare e archiviare le credenziali.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = newFolderInput,
                        onValueChange = { newFolderInput = it; folderError = null },
                        label = { Text("Nome cartella") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (folderError != null) {
                        Text(folderError!!, color = IronColors.Crimson, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = newFolderInput.trim()
                        if (trimmed.isEmpty()) {
                            folderError = "Inserisci il nome della cartella"
                            return@TextButton
                        }
                        showNewFolderDialog = false
                        onCreateFolder(trimmed)
                        chooseFolder(trimmed)
                        onShowMessage("Cartella '$trimmed' creata")
                    }
                ) {
                    Text("CREA", color = IronColors.CyanAccent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) { Text("Annulla") }
            }
        )
    }

    val targetRename = folderToRename
    if (targetRename != null) {
        AlertDialog(
            onDismissRequest = { folderToRename = null },
            title = { Text("Rinomina Cartella") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Tutte le credenziali presenti in '$targetRename' rimarranno salvate e verranno raggruppate sotto il nuovo nome.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = renameFolderInput,
                        onValueChange = { renameFolderInput = it; renameError = null },
                        label = { Text("Nuovo nome cartella") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (renameError != null) {
                        Text(renameError!!, color = IronColors.Crimson, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cleaned = renameFolderInput.trim().replace(Regex("\\s+"), " ")
                        if (cleaned.isEmpty()) {
                            renameError = "Inserisci un nome valido"
                            return@TextButton
                        }
                        folderToRename = null
                        if (!cleaned.equals(targetRename, ignoreCase = true)) {
                            onRenameFolder(targetRename, cleaned)
                            chooseFolder(cleaned)
                            onShowMessage("Cartella rinominata in '$cleaned'")
                        }
                    }
                ) {
                    Text("SALVA", color = IronColors.CyanAccent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { folderToRename = null }) { Text("Annulla") }
            }
        )
    }

    val targetDelete = folderToDelete
    if (targetDelete != null) {
        val affectedCount = entries.count {
            it.category.trim().equals(targetDelete.trim(), ignoreCase = true)
        }
        AlertDialog(
            onDismissRequest = { folderToDelete = null },
            title = { Text("Elimina Cartella '$targetDelete'?") },
            text = {
                Text(
                    if (affectedCount > 0) {
                        "La cartella verrà eliminata, ma le $affectedCount credenziali al suo interno NON andranno perse: verranno spostate automaticamente nella cartella 'Generale'."
                    } else {
                        "Vuoi eliminare questa cartella dall'elenco?"
                    },
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        folderToDelete = null
                        onDeleteFolder(targetDelete)
                        chooseFolder("Tutte")
                        onShowMessage("Cartella '$targetDelete' eliminata")
                    }
                ) {
                    Text("ELIMINA", color = IronColors.Crimson, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { folderToDelete = null }) { Text("Annulla") }
            }
        )
    }

    val movingItem = entryToMoveFolder
    if (movingItem != null) {
        val selectableFolders = folderTabs.filter { it != "Tutte" }
        AlertDialog(
            onDismissRequest = { entryToMoveFolder = null },
            title = { Text("Cartella per '${movingItem.title}'") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (f in selectableFolders) {
                        val isCurrent = f.equals(movingItem.category.trim(), ignoreCase = true)
                        TextButton(
                            onClick = {
                                entryToMoveFolder = null
                                onAssignEntryFolder(movingItem, f)
                                onShowMessage("Spostato in '$f'")
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = f,
                                    color = if (isCurrent) IronColors.CyanAccent else IronColors.Ivory,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal
                                )
                                if (isCurrent) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, tint = IronColors.CyanAccent)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        entryToMoveFolder = null
                        newFolderInput = ""
                        folderError = null
                        showNewFolderDialog = true
                    }
                ) {
                    Text("+ Nuova Cartella", color = IronColors.CyanAccent)
                }
            },
            dismissButton = {
                TextButton(onClick = { entryToMoveFolder = null }) { Text("Chiudi") }
            }
        )
    }
}

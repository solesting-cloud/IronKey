package com.ironkey.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ironkey.app.data.VaultEntry
import com.ironkey.app.security.ClipboardHelper
import com.ironkey.app.ui.components.IronCard
import com.ironkey.app.ui.theme.IronColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultListScreen(
    entries: List<VaultEntry>,
    availableFolders: List<String> = emptyList(),
    onCreateFolder: (String) -> Unit = {},
    onAssignEntryFolder: (VaultEntry, String) -> Unit = { _, _ -> },
    clipboardClearSeconds: Int,
    onSelectEntry: (VaultEntry) -> Unit,
    onAddNew: () -> Unit,
    onLockNow: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var selectedFolderFilter by remember { mutableStateOf("Tutte") }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderInput by remember { mutableStateOf("") }
    var folderError by remember { mutableStateOf<String?>(null) }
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
        entries.filter { e ->
            val matchesFolder = selectedFolderFilter == "Tutte" ||
                e.category.trim().equals(selectedFolderFilter.trim(), ignoreCase = true)
            val matchesQuery = q.isEmpty() ||
                e.title.lowercase().contains(q) ||
                e.username.lowercase().contains(q) ||
                e.url.lowercase().contains(q) ||
                e.category.lowercase().contains(q) ||
                e.notes.lowercase().contains(q)
            matchesFolder && matchesQuery
        }
    }

    Scaffold(
        containerColor = IronColors.Obsidian,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = IronColors.Obsidian),
                title = {
                    Column {
                        Text("IRONKEY VAULT", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "${filtered.size} di ${entries.size} elementi · Cartella: $selectedFolderFilter",
                            style = MaterialTheme.typography.labelMedium,
                            color = IronColors.Steel
                        )
                    }
                },
                actions = {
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
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Cerca account, sito, cartella...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Pulisci")
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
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
                        onClick = { selectedFolderFilter = folder },
                        label = { Text(folder) },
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
                            shape = RoundedCornerShape(10.dp)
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
                    contentPadding = PaddingValues(bottom = 84.dp)
                ) {
                    items(filtered, key = { it.id }) { item ->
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
                                Icon(
                                    imageVector = when (item.entryType()) {
                                        com.ironkey.app.data.EntryType.CARD -> Icons.Rounded.CreditCard
                                        com.ironkey.app.data.EntryType.NOTE -> Icons.Rounded.Description
                                        com.ironkey.app.data.EntryType.IDENTITY -> Icons.Rounded.Badge
                                        else -> Icons.Rounded.Key
                                    },
                                    contentDescription = null,
                                    tint = IronColors.CyanAccent
                                )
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
                                    Text(
                                        text = "$sub · " + item.category.trim().ifBlank { "Generale" },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = IronColors.Steel,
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
                                                onShowMessage("Password copiata (auto-pulizia " + clipboardClearSeconds + "s)")
                                        }
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copia password", tint = IronColors.Ivory)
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
                        selectedFolderFilter = trimmed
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

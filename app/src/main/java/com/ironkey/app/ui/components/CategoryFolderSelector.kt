package com.ironkey.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ironkey.app.ui.theme.IronColors

@Composable
fun CategoryFolderSelector(
    selectedCategory: String,
    availableFolders: List<String>,
    onSelectCategory: (String) -> Unit,
    onCreateAndSelectCategory: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val mergedFolders = remember(selectedCategory, availableFolders) {
        val list = mutableListOf<String>()
        if (selectedCategory.isNotBlank()) list.add(selectedCategory.trim())
        for (f in availableFolders) {
            val trimmed = f.trim()
            if (trimmed.isNotBlank() && list.none { it.equals(trimmed, ignoreCase = true) }) {
                list.add(trimmed)
            }
        }
        if (list.isEmpty()) list.add("Generale")
        list
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.FolderOpen,
                    contentDescription = null,
                    tint = IronColors.CyanAccent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Cartella: " + selectedCategory.trim().ifBlank { "Generale" },
                    style = MaterialTheme.typography.titleSmall,
                    color = IronColors.Ivory,
                    fontWeight = FontWeight.SemiBold
                )
            }

            OutlinedButton(
                onClick = {
                    newFolderName = ""
                    errorMsg = null
                    showCreateDialog = true
                },
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, IronColors.CyanAccent),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CreateNewFolder,
                    contentDescription = null,
                    tint = IronColors.CyanAccent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("Nuova Cartella", color = IronColors.CyanAccent, style = MaterialTheme.typography.labelLarge)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for (folder in mergedFolders) {
                val isSelected = folder.equals(selectedCategory.trim(), ignoreCase = true)
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelectCategory(folder) },
                    label = { Text(folder) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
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
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Crea Nuova Cartella") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Inserisci il nome della cartella dove archiviare le credenziali:",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = newFolderName,
                        onValueChange = {
                            newFolderName = it
                            errorMsg = null
                        },
                        label = { Text("Nome cartella (es. Banche, Casa, Lavoro)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (errorMsg != null) {
                        Text(errorMsg!!, color = IronColors.Crimson, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = newFolderName.trim()
                        if (trimmed.isEmpty()) {
                            errorMsg = "Inserisci un nome per la cartella"
                            return@TextButton
                        }
                        showCreateDialog = false
                        onCreateAndSelectCategory(trimmed)
                    }
                ) {
                    Text("CREA", color = IronColors.CyanAccent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("Annulla")
                }
            }
        )
    }
}

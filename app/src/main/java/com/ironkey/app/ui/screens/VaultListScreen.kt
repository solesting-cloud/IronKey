package com.ironkey.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import com.ironkey.app.data.EntryType
import com.ironkey.app.data.VaultEntry
import com.ironkey.app.security.ClipboardHelper
import com.ironkey.app.ui.components.IronCard
import com.ironkey.app.ui.components.entryTypeIcon
import com.ironkey.app.ui.theme.IronColors

@Composable
fun VaultListScreen(
    entries: List<VaultEntry>,
    clipboardClearSeconds: Int,
    onSelectEntry: (VaultEntry) -> Unit,
    onAddNew: () -> Unit,
    onLockNow: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("TUTTI") }

    val filters = listOf("TUTTI", "PREFERITI", "LOGIN", "CARD", "NOTE", "IDENTITY")
    val filterLabels = mapOf(
        "TUTTI" to "Tutti",
        "PREFERITI" to "Preferiti",
        "LOGIN" to "Login",
        "CARD" to "Carte",
        "NOTE" to "Note",
        "IDENTITY" to "Documenti"
    )

    val filtered = remember(entries, searchQuery, selectedFilter) {
        entries.filter { e ->
            val matchesFilter = when (selectedFilter) {
                "TUTTI" -> true
                "PREFERITI" -> e.isFavorite
                else -> e.type == selectedFilter
            }
            val q = searchQuery.trim().lowercase()
            val matchesQuery = q.isEmpty() ||
                e.title.lowercase().contains(q) ||
                e.username.lowercase().contains(q) ||
                e.url.lowercase().contains(q) ||
                e.category.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }

    Scaffold(
        containerColor = IronColors.Obsidian,
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAddNew,
                containerColor = IronColors.CyanAccent,
                contentColor = IronColors.Obsidian,
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Aggiungi")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("IRONKEY", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "${entries.size} elementi protetti",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                IconButton(onClick = onLockNow) {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = "Blocca Vault",
                        tint = IronColors.CyanAccent
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Cerca titoli, email, siti...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Pulisci")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = IronColors.Carbon,
                    unfocusedContainerColor = IronColors.Carbon,
                    focusedBorderColor = IronColors.CyanAccent,
                    unfocusedBorderColor = IronColors.TitaniumBorder
                )
            )

            Spacer(Modifier.height(10.dp))

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filters) { key ->
                    FilterChip(
                        selected = selectedFilter == key,
                        onClick = { selectedFilter = key },
                        label = { Text(filterLabels[key] ?: key) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = IronColors.CyanDim,
                            selectedLabelColor = IronColors.CyanAccent,
                            containerColor = IronColors.Carbon,
                            labelColor = IronColors.Steel
                        )
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = IronColors.TitaniumBorder,
                            modifier = Modifier.size(56.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            if (entries.isEmpty()) "Il tuo vault è vuoto" else "Nessun risultato",
                            style = MaterialTheme.typography.titleMedium,
                            color = IronColors.Steel
                        )
                        if (entries.isEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Tocca + per aggiungere la prima credenziale, carta o codice 2FA.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 88.dp)
                ) {
                    items(filtered, key = { it.id }) { entry ->
                        val type = entry.entryType()
                        IronCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onSelectEntry(entry) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(IronColors.Slate),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = entryTypeIcon(type),
                                        contentDescription = null,
                                        tint = IronColors.CyanAccent
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = entry.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (entry.isFavorite) {
                                            Spacer(Modifier.width(6.dp))
                                            Icon(
                                                Icons.Rounded.Star,
                                                contentDescription = null,
                                                tint = IronColors.Amber,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        if (entry.totpSecret.isNotBlank()) {
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                "2FA",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = IronColors.Emerald
                                            )
                                        }
                                    }
                                    val sub = when (type) {
                                        EntryType.LOGIN -> entry.username.ifBlank { entry.url }
                                        EntryType.CARD -> if (entry.cardNumber.length >= 4) "•••• ${entry.cardNumber.takeLast(4)}" else entry.cardHolder
                                        EntryType.NOTE -> entry.category
                                        EntryType.IDENTITY -> entry.documentNumber.ifBlank { entry.category }
                                    }
                                    if (sub.isNotBlank()) {
                                        Text(
                                            text = sub,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (type == EntryType.LOGIN && entry.password.isNotBlank()) {
                                    IconButton(onClick = {
                                        ClipboardHelper.copySensitive(
                                            context,
                                            entry.title,
                                            entry.password,
                                            clipboardClearSeconds
                                        )
                                        onShowMessage("Password copiata (auto-pulizia ${clipboardClearSeconds}s)")
                                    }) {
                                        Icon(
                                            Icons.Rounded.ContentCopy,
                                            contentDescription = "Copia password",
                                            tint = IronColors.Steel
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

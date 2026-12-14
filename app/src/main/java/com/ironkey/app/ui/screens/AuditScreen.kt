package com.ironkey.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironkey.app.data.EntryType
import com.ironkey.app.data.VaultEntry
import com.ironkey.app.security.PasswordGenerator
import com.ironkey.app.ui.components.IronCard
import com.ironkey.app.ui.theme.IronColors

@Composable
fun AuditScreen(
    entries: List<VaultEntry>,
    onSelectEntry: (VaultEntry) -> Unit
) {
    val logins = remember(entries) {
        entries.filter { it.entryType() == EntryType.LOGIN && it.password.isNotBlank() }
    }

    val weak = remember(logins) {
        logins.filter { PasswordGenerator.evaluateStrength(it.password) == PasswordGenerator.Strength.WEAK }
    }

    val reused = remember(logins) {
        val grouped = logins.groupBy { it.password }
        grouped.values.filter { it.size > 1 }.flatten()
    }

    val oneYearMs = 365L * 24 * 60 * 60 * 1000
    val old = remember(logins) {
        val now = System.currentTimeMillis()
        logins.filter { (now - it.updatedAt) > oneYearMs }
    }

    val healthScore = remember(logins, weak, reused, old) {
        if (logins.isEmpty()) 100
        else {
            val penalty = (weak.size * 18) + (reused.size * 15) + (old.size * 6)
            (100 - (penalty * 100 / (logins.size * 25).coerceAtLeast(100))).coerceIn(0, 100)
        }
    }

    val scoreColor = when {
        healthScore >= 85 -> IronColors.Emerald
        healthScore >= 60 -> IronColors.Amber
        else -> IronColors.Crimson
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 12.dp)
    ) {
        item {
            Text("SECURITY AUDIT", style = MaterialTheme.typography.headlineSmall)
            Text("Analisi crittografica 100% locale", style = MaterialTheme.typography.bodySmall)
        }

        item {
            IronCard(modifier = Modifier.fillMaxWidth(), borderColor = scoreColor) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("SALUTE DEL VAULT", style = MaterialTheme.typography.labelMedium, color = IronColors.Steel)
                        Text("${logins.size} login analizzati", style = MaterialTheme.typography.bodySmall)
                    }
                    Text(
                        "$healthScore/100",
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        color = scoreColor
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatChip("Deboli", weak.size, IronColors.Crimson, Modifier.weight(1f))
                StatChip("Duplicate", reused.size, IronColors.Amber, Modifier.weight(1f))
                StatChip(">1 Anno", old.size, IronColors.CyanAccent, Modifier.weight(1f))
            }
        }

        if (weak.isNotEmpty()) {
            item { Text("Password Deboli", style = MaterialTheme.typography.titleMedium, color = IronColors.Crimson) }
            items(weak) { entry ->
                AuditEntryRow(entry, "Bassa entropia", IronColors.Crimson) { onSelectEntry(entry) }
            }
        }

        if (reused.isNotEmpty()) {
            item { Text("Password Riutilizzate", style = MaterialTheme.typography.titleMedium, color = IronColors.Amber) }
            items(reused) { entry ->
                AuditEntryRow(entry, "Usata su più account", IronColors.Amber) { onSelectEntry(entry) }
            }
        }

        if (old.isNotEmpty()) {
            item { Text("Password Datate (>12 mesi)", style = MaterialTheme.typography.titleMedium, color = IronColors.CyanAccent) }
            items(old) { entry ->
                AuditEntryRow(entry, "Consigliato aggiornamento", IronColors.CyanAccent) { onSelectEntry(entry) }
            }
        }
    }
}

@Composable
private fun StatChip(label: String, count: Int, color: Color, modifier: Modifier) {
    IronCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(count.toString(), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = color)
            Text(label, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun AuditEntryRow(entry: VaultEntry, issue: String, color: Color, onClick: () -> Unit) {
    IronCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(entry.title, style = MaterialTheme.typography.titleSmall)
                Text(entry.username, style = MaterialTheme.typography.bodySmall)
            }
            Text(issue, style = MaterialTheme.typography.labelMedium, color = color)
        }
    }
}

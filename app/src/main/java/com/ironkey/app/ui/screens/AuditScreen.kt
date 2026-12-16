package com.ironkey.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ironkey.app.data.ExpiryStatus
import com.ironkey.app.data.ExtraFieldsCodec
import com.ironkey.app.data.VaultEntry
import com.ironkey.app.security.OfflineWeakPasswordChecker
import com.ironkey.app.ui.components.IronCard
import com.ironkey.app.ui.theme.IronColors

private data class AuditFinding(
    val entry: VaultEntry,
    val title: String,
    val reason: String,
    val isCritical: Boolean
)

@Composable
fun AuditScreen(
    entries: List<VaultEntry>,
    onSelectEntry: (VaultEntry) -> Unit
) {
    val findings = remember(entries) {
        val list = mutableListOf<AuditFinding>()
        val pwCounts = entries.filter { it.password.isNotBlank() }
            .groupingBy { it.password }
            .eachCount()

        for (e in entries) {
            if (e.password.isNotBlank()) {
                val weakReason = OfflineWeakPasswordChecker.evaluate(e.password)
                if (weakReason != null) {
                    list.add(AuditFinding(e, e.title, weakReason, isCritical = true))
                }
                val dupCount = pwCounts[e.password] ?: 1
                if (dupCount > 1) {
                    list.add(
                        AuditFinding(
                            e,
                            e.title,
                            "Password riutilizzata su $dupCount account diversi",
                            isCritical = false
                        )
                    )
                }
            }
            if (e.cardExpiry.isNotBlank()) {
                val exp = ExtraFieldsCodec.checkCardExpiry(e.cardExpiry)
                if (exp.status == ExpiryStatus.EXPIRED || exp.status == ExpiryStatus.EXPIRING_SOON) {
                    list.add(
                        AuditFinding(
                            e,
                            e.title,
                            exp.message,
                            isCritical = exp.status == ExpiryStatus.EXPIRED
                        )
                    )
                }
            }
        }
        list
    }

    val score = remember(entries, findings) {
        if (entries.isEmpty()) 100
        else (100 - (findings.size * 12)).coerceIn(15, 100)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("SICUREZZA & SCADENZE (OFFLINE)", style = MaterialTheme.typography.headlineSmall)

        IronCard(modifier = Modifier.fillMaxWidth(), borderColor = IronColors.CyanAccent) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Punteggio Salute Vault", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${entries.size} voci analizzate · ${findings.size} avvisi rilevati",
                        style = MaterialTheme.typography.bodySmall,
                        color = IronColors.Steel
                    )
                }
                Text(
                    text = "$score%",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = when {
                        score >= 80 -> IronColors.Emerald
                        score >= 50 -> IronColors.Amber
                        else -> IronColors.Crimson
                    }
                )
            }
        }

        if (findings.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = IronColors.Emerald, modifier = Modifier.size(48.dp))
                    Text("Nessuna vulnerabilita o scadenza imminente rilevata!", color = IronColors.Emerald)
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(findings) { f ->
                    IronCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onSelectEntry(f.entry) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (f.isCritical) Icons.Rounded.GppBad else Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = if (f.isCritical) IronColors.Crimson else IronColors.Amber
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(f.title, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = f.reason,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (f.isCritical) IronColors.Crimson else IronColors.Amber
                                )
                            }
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = IronColors.Steel)
                        }
                    }
                }
            }
        }
    }
}

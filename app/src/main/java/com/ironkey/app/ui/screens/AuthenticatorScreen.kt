package com.ironkey.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironkey.app.data.VaultEntry
import com.ironkey.app.security.ClipboardHelper
import com.ironkey.app.security.TotpGenerator
import com.ironkey.app.ui.components.IronCard
import com.ironkey.app.ui.components.TotpCountdownRing
import com.ironkey.app.ui.theme.IronColors
import kotlinx.coroutines.delay

@Composable
fun AuthenticatorScreen(
    totpEntries: List<VaultEntry>,
    clipboardClearSeconds: Int,
    onQuickScanNewTotp: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(1000L)
        }
    }

    Scaffold(
        containerColor = IronColors.Obsidian,
        floatingActionButton = {
            FloatingActionButton(
                onClick = onQuickScanNewTotp,
                containerColor = IronColors.CyanAccent,
                contentColor = IronColors.Obsidian
            ) {
                Icon(Icons.Rounded.QrCodeScanner, contentDescription = "Scansiona QR 2FA")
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
            Text("AUTENTICATORE 2FA", style = MaterialTheme.typography.headlineSmall)
            Text("Codici TOTP generati 100% offline", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(14.dp))

            if (totpEntries.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "Nessun codice 2FA configurato.\nTocca l'icona QR per scansionarne uno.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 88.dp)
                ) {
                    items(totpEntries, key = { it.id }) { entry ->
                        val code = TotpGenerator.generateCode(entry.totpSecret, nowMillis)
                        val rem = TotpGenerator.remainingSeconds(nowMillis)
                        val formatted = if (code.length == 6) "${code.substring(0, 3)} ${code.substring(3)}" else code
                        IronCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                ClipboardHelper.copySensitive(context, "2FA ${entry.title}", code, clipboardClearSeconds)
                                onShowMessage("Codice 2FA copiato")
                            }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(entry.title, style = MaterialTheme.typography.titleMedium)
                                    if (entry.username.isNotBlank()) {
                                        Text(entry.username, style = MaterialTheme.typography.bodySmall)
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = formatted,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 26.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = IronColors.CyanAccent
                                    )
                                }
                                TotpCountdownRing(remainingSeconds = rem)
                            }
                        }
                    }
                }
            }
        }
    }
}

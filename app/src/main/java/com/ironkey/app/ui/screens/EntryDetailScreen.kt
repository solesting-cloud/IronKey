package com.ironkey.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironkey.app.data.EntryType
import com.ironkey.app.data.VaultEntry
import com.ironkey.app.security.ClipboardHelper
import com.ironkey.app.security.TotpGenerator
import com.ironkey.app.ui.components.IronCard
import com.ironkey.app.ui.components.StrengthMeter
import com.ironkey.app.ui.components.TotpCountdownRing
import com.ironkey.app.ui.theme.IronColors
import kotlinx.coroutines.delay
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryDetailScreen(
    entry: VaultEntry,
    clipboardClearSeconds: Int,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onToggleFavorite: () -> Unit,
    onMoveToTrash: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var showSecret by remember { mutableStateOf(false) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(entry.totpSecret) {
        if (entry.totpSecret.isNotBlank()) {
            while (true) {
                nowMillis = System.currentTimeMillis()
                delay(1000L)
            }
        }
    }

    fun copyField(label: String, value: String) {
        ClipboardHelper.copySensitive(context, label, value, clipboardClearSeconds)
        onShowMessage("$label copiato (auto-pulizia ${clipboardClearSeconds}s)")
    }

    val type = entry.entryType()

    Scaffold(
        containerColor = IronColors.Obsidian,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = IronColors.Obsidian),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Indietro")
                    }
                },
                title = { Text(entry.title, maxLines = 1) },
                actions = {
                    IconButton(onClick = onToggleFavorite) {
                        Icon(
                            if (entry.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            contentDescription = "Preferito",
                            tint = if (entry.isFavorite) IronColors.Amber else IronColors.Steel
                        )
                    }
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Modifica", tint = IronColors.CyanAccent)
                    }
                    IconButton(onClick = onMoveToTrash) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Cestino", tint = IronColors.Crimson)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (entry.totpSecret.isNotBlank()) {
                val code = TotpGenerator.generateCode(entry.totpSecret, nowMillis)
                val rem = TotpGenerator.remainingSeconds(nowMillis)
                val formattedCode = if (code.length == 6) "${code.substring(0, 3)} ${code.substring(3)}" else code
                IronCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = IronColors.CyanAccent,
                    onClick = { copyField("Codice 2FA", code) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("AUTENTICATORE 2FA (TOTP)", style = MaterialTheme.typography.labelMedium, color = IronColors.CyanAccent)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = formattedCode,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Bold,
                                color = IronColors.Ivory
                            )
                        }
                        TotpCountdownRing(remainingSeconds = rem)
                    }
                }
            }

            IronCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (type == EntryType.LOGIN) {
                        DetailField("Username / Email", entry.username) { copyField("Username", entry.username) }
                        DetailSecretField(
                            label = "Password",
                            value = entry.password,
                            revealed = showSecret,
                            onToggleReveal = { showSecret = !showSecret },
                            onCopy = { copyField("Password", entry.password) }
                        )
                        if (entry.password.isNotBlank()) {
                            StrengthMeter(password = entry.password)
                        }
                        if (entry.url.isNotBlank()) {
                            DetailField("Sito Web / App", entry.url) { copyField("URL", entry.url) }
                        }
                    }

                    if (type == EntryType.CARD) {
                        DetailField("Intestatario", entry.cardHolder) { copyField("Intestatario", entry.cardHolder) }
                        DetailSecretField(
                            label = "Numero Carta",
                            value = entry.cardNumber,
                            revealed = showSecret,
                            onToggleReveal = { showSecret = !showSecret },
                            onCopy = { copyField("Numero Carta", entry.cardNumber) }
                        )
                        DetailField("Scadenza", entry.cardExpiry) { copyField("Scadenza", entry.cardExpiry) }
                        DetailSecretField(
                            label = "CVV",
                            value = entry.cardCvv,
                            revealed = showSecret,
                            onToggleReveal = { showSecret = !showSecret },
                            onCopy = { copyField("CVV", entry.cardCvv) }
                        )
                        if (entry.cardPin.isNotBlank()) {
                            DetailSecretField(
                                label = "PIN",
                                value = entry.cardPin,
                                revealed = showSecret,
                                onToggleReveal = { showSecret = !showSecret },
                                onCopy = { copyField("PIN", entry.cardPin) }
                            )
                        }
                    }

                    if (type == EntryType.IDENTITY) {
                        DetailField("Numero Documento / IBAN / CF", entry.documentNumber) {
                            copyField("Documento", entry.documentNumber)
                        }
                    }

                    if (entry.notes.isNotBlank()) {
                        HorizontalDivider(color = IronColors.TitaniumBorder)
                        DetailField("Note Sicure", entry.notes) { copyField("Note", entry.notes) }
                    }
                }
            }

            // Password History
            val historyItems = remember(entry.passwordHistoryJson) {
                runCatching {
                    val arr = JSONArray(entry.passwordHistoryJson)
                    (0 until arr.length()).map { i ->
                        val obj = arr.getJSONObject(i)
                        obj.optString("password") to obj.optLong("changedAt")
                    }
                }.getOrDefault(emptyList())
            }

            if (historyItems.isNotEmpty()) {
                val fmt = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ITALY) }
                IronCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("STORICO PASSWORD (${historyItems.size})", style = MaterialTheme.typography.labelMedium, color = IronColors.Steel)
                        historyItems.reversed().forEach { (oldPw, ts) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        if (showSecret) oldPw else "••••••••••••",
                                        fontFamily = FontFamily.Monospace,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Text(fmt.format(Date(ts)), style = MaterialTheme.typography.bodySmall)
                                }
                                IconButton(onClick = { copyField("Vecchia password", oldPw) }) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copia", tint = IronColors.Steel)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailField(label: String, value: String, onCopy: () -> Unit) {
    if (value.isBlank()) return
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(2.dp))
            Text(value, style = MaterialTheme.typography.bodyMedium)
        }
        IconButton(onClick = onCopy) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copia", tint = IronColors.CyanAccent)
        }
    }
}

@Composable
private fun DetailSecretField(
    label: String,
    value: String,
    revealed: Boolean,
    onToggleReveal: () -> Unit,
    onCopy: () -> Unit
) {
    if (value.isBlank()) return
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(2.dp))
            Text(
                text = if (revealed) value else "•".repeat(value.length.coerceIn(8, 18)),
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        Row {
            IconButton(onClick = onToggleReveal) {
                Icon(
                    if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = "Rivela",
                    tint = IronColors.Steel
                )
            }
            IconButton(onClick = onCopy) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copia", tint = IronColors.CyanAccent)
            }
        }
    }
}

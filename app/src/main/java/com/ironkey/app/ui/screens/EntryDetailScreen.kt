package com.ironkey.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.ironkey.app.data.ExpiryStatus
import com.ironkey.app.data.ExtraFieldsCodec
import com.ironkey.app.data.VaultEntry
import com.ironkey.app.security.ClipboardHelper
import com.ironkey.app.security.TotpGenerator
import com.ironkey.app.ui.components.IronCard
import com.ironkey.app.ui.theme.IronColors
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryDetailScreen(
    entry: VaultEntry,
    clipboardClearSeconds: Int,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: (VaultEntry) -> Unit = {},
    onToggleFavorite: () -> Unit,
    onMoveToTrash: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var showLoginSecret by remember { mutableStateOf(false) }
    var showCardSecret by remember { mutableStateOf(false) }
    var showCustomSecret by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val parsedNotes = remember(entry.notes) {
        ExtraFieldsCodec.parseNotesAndCustomFields(entry.notes)
    }
    val passwordHistory = remember(entry.passwordHistoryJson) {
        ExtraFieldsCodec.parsePasswordHistory(entry.passwordHistoryJson)
    }
    val cardExpiryCheck = remember(entry.cardExpiry) {
        ExtraFieldsCodec.checkCardExpiry(entry.cardExpiry)
    }

    val hasLoginData = entry.username.isNotBlank() ||
        entry.password.isNotBlank() ||
        entry.url.isNotBlank() ||
        entry.totpSecret.isNotBlank()
    val hasCardData = entry.cardHolder.isNotBlank() ||
        entry.cardNumber.isNotBlank() ||
        entry.cardExpiry.isNotBlank() ||
        entry.cardCvv.isNotBlank() ||
        entry.cardPin.isNotBlank()
    val hasIdentityData = entry.documentNumber.isNotBlank() ||
        (!hasCardData && entry.cardHolder.isNotBlank())
    val hasNoteData = parsedNotes.plainNotes.isNotBlank() || parsedNotes.customFields.isNotEmpty()

    var selectedSection by remember { mutableStateOf("ALL") }

    if (entry.totpSecret.isNotBlank()) {
        LaunchedEffect(Unit) {
            while (true) {
                delay(1000L)
                nowMs = System.currentTimeMillis()
            }
        }
    }

    fun copyVal(label: String, valStr: String) {
        ClipboardHelper.copySensitive(
            context = context,
            label = label,
            value = valStr,
            clearAfterSeconds = clipboardClearSeconds
        )
        onShowMessage("$label copiato (auto-pulizia ${clipboardClearSeconds}s)")
    }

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
                    IconButton(onClick = { onDuplicate(entry) }) {
                        Icon(Icons.Rounded.FileCopy, contentDescription = "Duplica voce", tint = IronColors.Ivory)
                    }
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Modifica", tint = IronColors.CyanAccent)
                    }
                    IconButton(onClick = onMoveToTrash) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Elimina", tint = IronColors.Crimson)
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
            if (cardExpiryCheck.status == ExpiryStatus.EXPIRED || cardExpiryCheck.status == ExpiryStatus.EXPIRING_SOON) {
                Surface(
                    color = if (cardExpiryCheck.status == ExpiryStatus.EXPIRED) IronColors.Crimson.copy(alpha = 0.2f) else IronColors.Amber.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = if (cardExpiryCheck.status == ExpiryStatus.EXPIRED) IronColors.Crimson else IronColors.Amber
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = cardExpiryCheck.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (cardExpiryCheck.status == ExpiryStatus.EXPIRED) IronColors.Crimson else IronColors.Amber,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedSection == "ALL",
                    onClick = { selectedSection = "ALL" },
                    label = { Text("Tutto") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = IronColors.CyanDim,
                        selectedLabelColor = IronColors.CyanAccent
                    )
                )
                FilterChip(
                    selected = selectedSection == "LOGIN",
                    onClick = { selectedSection = "LOGIN" },
                    label = { Text("Login") },
                    leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = IronColors.CyanDim,
                        selectedLabelColor = IronColors.CyanAccent,
                        selectedLeadingIconColor = IronColors.CyanAccent
                    )
                )
                FilterChip(
                    selected = selectedSection == "CARD",
                    onClick = { selectedSection = "CARD" },
                    label = { Text("Carta") },
                    leadingIcon = { Icon(Icons.Rounded.CreditCard, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = IronColors.CyanDim,
                        selectedLabelColor = IronColors.CyanAccent,
                        selectedLeadingIconColor = IronColors.CyanAccent
                    )
                )
                FilterChip(
                    selected = selectedSection == "IDENTITY",
                    onClick = { selectedSection = "IDENTITY" },
                    label = { Text("Documento") },
                    leadingIcon = { Icon(Icons.Rounded.Badge, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = IronColors.CyanDim,
                        selectedLabelColor = IronColors.CyanAccent,
                        selectedLeadingIconColor = IronColors.CyanAccent
                    )
                )
                FilterChip(
                    selected = selectedSection == "NOTE",
                    onClick = { selectedSection = "NOTE" },
                    label = { Text("Nota Sicura") },
                    leadingIcon = { Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = IronColors.CyanDim,
                        selectedLabelColor = IronColors.CyanAccent,
                        selectedLeadingIconColor = IronColors.CyanAccent
                    )
                )
            }

            // 1. LOGIN & 2FA SECTION + PASSWORD HISTORY
            val showLoginCard = when (selectedSection) {
                "ALL" -> hasLoginData || (!hasCardData && !hasIdentityData && !hasNoteData)
                "LOGIN" -> true
                else -> false
            }
            if (showLoginCard) {
                IronCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Key, contentDescription = null, tint = IronColors.CyanAccent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Credenziali Login & Account", style = MaterialTheme.typography.titleMedium, color = IronColors.CyanAccent)
                            }
                            if (entry.password.isNotBlank()) {
                                IconButton(onClick = { showLoginSecret = !showLoginSecret }) {
                                    Icon(
                                        imageVector = if (showLoginSecret) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "Mostra/Nascondi password",
                                        tint = IronColors.CyanAccent
                                    )
                                }
                            }
                        }

                        if (entry.username.isNotBlank()) {
                            DetailRow("Username / Email", entry.username, false) {
                                copyVal("Username", entry.username)
                            }
                        }

                        if (entry.password.isNotBlank()) {
                            DetailRow(
                                label = "Password",
                                value = if (showLoginSecret) entry.password else "••••••••••••",
                                monospace = true,
                                extraAction = {
                                    IconButton(onClick = { showLoginSecret = !showLoginSecret }) {
                                        Icon(
                                            if (showLoginSecret) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = "Mostra/Nascondi"
                                        )
                                    }
                                },
                                onCopy = { copyVal("Password", entry.password) }
                            )
                        }

                        if (entry.url.isNotBlank()) {
                            DetailRow("Sito / URL", entry.url, false) {
                                copyVal("URL", entry.url)
                            }
                        }

                        if (entry.totpSecret.isNotBlank()) {
                            val code = remember(entry.totpSecret, nowMs / 30_000L) {
                                TotpGenerator.generateCode(entry.totpSecret, nowMs)
                            }
                            val rem = TotpGenerator.remainingSeconds(nowMs)
                            HorizontalDivider(color = IronColors.TitaniumBorder)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("Codice 2FA TOTP", style = MaterialTheme.typography.labelMedium, color = IronColors.CyanAccent)
                                    Text(
                                        text = code,
                                        style = MaterialTheme.typography.headlineMedium.copy(fontFamily = FontFamily.Monospace),
                                        color = IronColors.CyanAccent,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text("Scade tra ${rem}s", style = MaterialTheme.typography.bodySmall)
                                }
                                IconButton(onClick = { copyVal("Codice 2FA", code) }) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copia 2FA")
                                }
                            }
                        }

                        if (passwordHistory.isNotEmpty()) {
                            HorizontalDivider(color = IronColors.TitaniumBorder)
                            TextButton(
                                onClick = { showHistory = !showHistory },
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Icon(Icons.Rounded.History, contentDescription = null, tint = IronColors.Amber, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (showHistory) "Nascondi cronologia password (${passwordHistory.size})"
                                    else "Cronologia password precedenti (${passwordHistory.size})",
                                    color = IronColors.Amber
                                )
                            }
                            if (showHistory) {
                                passwordHistory.forEach { hist ->
                                    DetailRow(
                                        label = "Precedente · " + ExtraFieldsCodec.formatTimestamp(hist.timestamp),
                                        value = if (showLoginSecret) hist.password else "••••••••••••",
                                        monospace = true,
                                        onCopy = { copyVal("Password precedente", hist.password) }
                                    )
                                }
                            }
                        }

                        if (!hasLoginData) {
                            Text(
                                "Nessun dato di login salvato su questa voce. Puoi aggiungerli in Modifica.",
                                style = MaterialTheme.typography.bodySmall,
                                color = IronColors.Steel
                            )
                        }
                    }
                }
            }

            // 2. CARTA SECTION
            val showCardSection = when (selectedSection) {
                "ALL" -> hasCardData
                "CARD" -> true
                else -> false
            }
            if (showCardSection) {
                IronCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.CreditCard, contentDescription = null, tint = IronColors.Emerald, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Dati Carta", style = MaterialTheme.typography.titleMedium, color = IronColors.Emerald)
                            }
                            if (entry.cardNumber.isNotBlank() || entry.cardCvv.isNotBlank() || entry.cardPin.isNotBlank()) {
                                IconButton(onClick = { showCardSecret = !showCardSecret }) {
                                    Icon(
                                        imageVector = if (showCardSecret) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "Mostra/Nascondi dati carta",
                                        tint = IronColors.Emerald
                                    )
                                }
                            }
                        }

                        if (entry.cardHolder.isNotBlank()) {
                            DetailRow("Intestatario", entry.cardHolder, false) {
                                copyVal("Intestatario", entry.cardHolder)
                            }
                        }
                        if (entry.cardNumber.isNotBlank()) {
                            DetailRow(
                                label = "Numero Carta",
                                value = if (showCardSecret) entry.cardNumber else "•••• •••• •••• " + entry.cardNumber.takeLast(4),
                                monospace = true,
                                extraAction = {
                                    IconButton(onClick = { showCardSecret = !showCardSecret }) {
                                        Icon(
                                            if (showCardSecret) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = "Mostra/Nascondi numero carta"
                                        )
                                    }
                                },
                                onCopy = { copyVal("Numero Carta", entry.cardNumber) }
                            )
                        }
                        if (entry.cardExpiry.isNotBlank()) {
                            DetailRow("Scadenza", entry.cardExpiry, true) {
                                copyVal("Scadenza", entry.cardExpiry)
                            }
                        }
                        if (entry.cardCvv.isNotBlank()) {
                            DetailRow(
                                label = "CVV",
                                value = if (showCardSecret) entry.cardCvv else "•••",
                                monospace = true,
                                extraAction = {
                                    IconButton(onClick = { showCardSecret = !showCardSecret }) {
                                        Icon(
                                            if (showCardSecret) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = "Mostra/Nascondi CVV"
                                        )
                                    }
                                },
                                onCopy = { copyVal("CVV", entry.cardCvv) }
                            )
                        }
                        if (entry.cardPin.isNotBlank()) {
                            DetailRow(
                                label = "PIN",
                                value = if (showCardSecret) entry.cardPin else "••••",
                                monospace = true,
                                extraAction = {
                                    IconButton(onClick = { showCardSecret = !showCardSecret }) {
                                        Icon(
                                            if (showCardSecret) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = "Mostra/Nascondi PIN"
                                        )
                                    }
                                },
                                onCopy = { copyVal("PIN", entry.cardPin) }
                            )
                        }
                        if (!hasCardData) {
                            Text(
                                "Nessun dato carta salvato su questa voce. Puoi aggiungerli in Modifica.",
                                style = MaterialTheme.typography.bodySmall,
                                color = IronColors.Steel
                            )
                        }
                    }
                }
            }

            // 3. DOCUMENTO SECTION
            val showIdentitySection = when (selectedSection) {
                "ALL" -> hasIdentityData
                "IDENTITY" -> true
                else -> false
            }
            if (showIdentitySection) {
                IronCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Badge, contentDescription = null, tint = IronColors.Amber, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Dati Documento", style = MaterialTheme.typography.titleMedium, color = IronColors.Amber)
                        }

                        if (entry.cardHolder.isNotBlank()) {
                            DetailRow("Intestatario / Nome", entry.cardHolder, false) {
                                copyVal("Intestatario", entry.cardHolder)
                            }
                        }
                        if (entry.documentNumber.isNotBlank()) {
                            DetailRow("Numero Documento / CF", entry.documentNumber, true) {
                                copyVal("Documento", entry.documentNumber)
                            }
                        }
                        if (!hasIdentityData) {
                            Text(
                                "Nessun dato documento salvato su questa voce. Puoi aggiungerli in Modifica.",
                                style = MaterialTheme.typography.bodySmall,
                                color = IronColors.Steel
                            )
                        }
                    }
                }
            }

            // 4. NOTA SICURA & CAMPI PERSONALIZZATI SECTION
            val showNoteSection = when (selectedSection) {
                "ALL" -> hasNoteData
                "NOTE" -> true
                else -> false
            }
            if (showNoteSection) {
                IronCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Description, contentDescription = null, tint = IronColors.CyanAccent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Nota Sicura & Campi Extra", style = MaterialTheme.typography.titleMedium, color = IronColors.CyanAccent)
                            }
                            if (parsedNotes.customFields.any { it.isSecret }) {
                                IconButton(onClick = { showCustomSecret = !showCustomSecret }) {
                                    Icon(
                                        imageVector = if (showCustomSecret) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "Mostra/Nascondi campi extra",
                                        tint = IronColors.CyanAccent
                                    )
                                }
                            }
                        }

                        for (cf in parsedNotes.customFields) {
                            val displayVal = if (cf.isSecret && !showCustomSecret) "••••••••••••" else cf.value
                            DetailRow(
                                label = cf.label,
                                value = displayVal,
                                monospace = cf.isSecret,
                                onCopy = { copyVal(cf.label, cf.value) }
                            )
                        }

                        if (parsedNotes.plainNotes.isNotBlank()) {
                            Text(parsedNotes.plainNotes, style = MaterialTheme.typography.bodyMedium)
                            TextButton(
                                onClick = { copyVal("Nota Sicura", parsedNotes.plainNotes) },
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copia Nota")
                            }
                        } else if (parsedNotes.customFields.isEmpty()) {
                            Text(
                                "Nessuna nota o campo extra salvato su questa voce.",
                                style = MaterialTheme.typography.bodySmall,
                                color = IronColors.Steel
                            )
                        }
                    }
                }
            }

            Text(
                "Cartella: " + entry.category.trim().ifBlank { "Generale" },
                style = MaterialTheme.typography.labelMedium,
                color = IronColors.Steel
            )
        }
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    monospace: Boolean,
    extraAction: (@Composable () -> Unit)? = null,
    onCopy: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = IronColors.Steel)
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                style = if (monospace) {
                    MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace)
                } else {
                    MaterialTheme.typography.bodyLarge
                }
            )
        }
        extraAction?.invoke()
        IconButton(onClick = onCopy) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copia $label")
        }
    }
}

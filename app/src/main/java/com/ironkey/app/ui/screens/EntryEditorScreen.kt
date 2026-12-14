package com.ironkey.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ironkey.app.data.EntryType
import com.ironkey.app.data.VaultEntry
import com.ironkey.app.security.PasswordGenerator
import com.ironkey.app.ui.components.StrengthMeter
import com.ironkey.app.ui.theme.IronColors
import org.json.JSONArray
import org.json.JSONObject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryEditorScreen(
    existing: VaultEntry?,
    scannedTotpSecret: String?,
    scannedTotpIssuer: String?,
    onClearScannedTotp: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onSave: (VaultEntry) -> Unit,
    onCancel: () -> Unit
) {
    var selectedType by remember { mutableStateOf(existing?.entryType() ?: EntryType.LOGIN) }
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var username by remember { mutableStateOf(existing?.username ?: "") }
    var password by remember { mutableStateOf(existing?.password ?: "") }
    var url by remember { mutableStateOf(existing?.url ?: "") }
    var totpSecret by remember { mutableStateOf(existing?.totpSecret ?: "") }
    var totpIssuer by remember { mutableStateOf(existing?.totpIssuer ?: "") }
    var cardHolder by remember { mutableStateOf(existing?.cardHolder ?: "") }
    var cardNumber by remember { mutableStateOf(existing?.cardNumber ?: "") }
    var cardExpiry by remember { mutableStateOf(existing?.cardExpiry ?: "") }
    var cardCvv by remember { mutableStateOf(existing?.cardCvv ?: "") }
    var cardPin by remember { mutableStateOf(existing?.cardPin ?: "") }
    var documentNumber by remember { mutableStateOf(existing?.documentNumber ?: "") }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var category by remember { mutableStateOf(existing?.category ?: "Generale") }

    LaunchedEffect(scannedTotpSecret) {
        if (!scannedTotpSecret.isNullOrBlank()) {
            totpSecret = scannedTotpSecret
            if (!scannedTotpIssuer.isNullOrBlank()) {
                totpIssuer = scannedTotpIssuer
                if (title.isBlank()) title = scannedTotpIssuer
            }
            onClearScannedTotp()
        }
    }

    Scaffold(
        containerColor = IronColors.Obsidian,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = IronColors.Obsidian),
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Annulla")
                    }
                },
                title = { Text(if (existing == null) "Nuovo Elemento" else "Modifica Elemento") },
                actions = {
                    TextButton(
                        enabled = title.isNotBlank(),
                        onClick = {
                            val updatedHistory = buildPasswordHistory(existing, password)
                            val entry = (existing ?: VaultEntry(title = title.trim())).copy(
                                type = selectedType.name,
                                title = title.trim(),
                                username = username.trim(),
                                password = password,
                                url = url.trim(),
                                totpSecret = totpSecret.trim().uppercase().replace(" ", ""),
                                totpIssuer = totpIssuer.trim(),
                                cardHolder = cardHolder.trim(),
                                cardNumber = cardNumber.trim(),
                                cardExpiry = cardExpiry.trim(),
                                cardCvv = cardCvv.trim(),
                                cardPin = cardPin.trim(),
                                documentNumber = documentNumber.trim(),
                                notes = notes.trim(),
                                category = category.trim().ifBlank { "Generale" },
                                passwordHistoryJson = updatedHistory,
                                updatedAt = System.currentTimeMillis()
                            )
                            onSave(entry)
                        }
                    ) {
                        Text("SALVA", fontWeight = FontWeight.Bold, color = IronColors.CyanAccent)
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EntryType.entries.forEach { t ->
                    FilterChip(
                        selected = selectedType == t,
                        onClick = { selectedType = t },
                        label = { Text(t.label) }
                    )
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Titolo *") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            when (selectedType) {
                EntryType.LOGIN -> {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Username / Email") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        trailingIcon = {
                            IconButton(onClick = {
                                password = PasswordGenerator.generateRandom(length = 20)
                            }) {
                                Icon(
                                    Icons.Rounded.AutoAwesome,
                                    contentDescription = "Genera password",
                                    tint = IronColors.CyanAccent
                                )
                            }
                        }
                    )
                    StrengthMeter(password = password)
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("Sito Web / Dominio (es. amazon.it)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = totpSecret,
                        onValueChange = { totpSecret = it },
                        label = { Text("Chiave 2FA TOTP (Base32) — opzionale") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        trailingIcon = {
                            IconButton(onClick = onOpenQrScanner) {
                                Icon(
                                    Icons.Rounded.QrCodeScanner,
                                    contentDescription = "Scansiona QR 2FA",
                                    tint = IronColors.CyanAccent
                                )
                            }
                        }
                    )
                }

                EntryType.CARD -> {
                    OutlinedTextField(
                        value = cardHolder,
                        onValueChange = { cardHolder = it },
                        label = { Text("Intestatario") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = cardNumber,
                        onValueChange = { cardNumber = it },
                        label = { Text("Numero Carta") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = cardExpiry,
                            onValueChange = { cardExpiry = it },
                            label = { Text("MM/AA") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = cardCvv,
                            onValueChange = { cardCvv = it },
                            label = { Text("CVV") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = cardPin,
                        onValueChange = { cardPin = it },
                        label = { Text("PIN (opzionale)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                EntryType.IDENTITY -> {
                    OutlinedTextField(
                        value = documentNumber,
                        onValueChange = { documentNumber = it },
                        label = { Text("Numero Documento / Codice Fiscale / IBAN") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                EntryType.NOTE -> Unit
            }

            OutlinedTextField(
                value = category,
                onValueChange = { category = it },
                label = { Text("Categoria / Cartella") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Note Sicure") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun buildPasswordHistory(existing: VaultEntry?, newPassword: String): String {
    if (existing == null || existing.password.isBlank() || existing.password == newPassword) {
        return existing?.passwordHistoryJson ?: "[]"
    }
    return runCatching {
        val arr = JSONArray(existing.passwordHistoryJson)
        arr.put(
            JSONObject().apply {
                put("password", existing.password)
                put("changedAt", System.currentTimeMillis())
            }
        )
        arr.toString()
    }.getOrDefault(existing.passwordHistoryJson)
}

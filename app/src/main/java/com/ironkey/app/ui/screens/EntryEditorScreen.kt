package com.ironkey.app.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ironkey.app.data.CustomFieldItem
import com.ironkey.app.data.EntryType
import com.ironkey.app.data.ExtraFieldsCodec
import com.ironkey.app.data.VaultEntry
import com.ironkey.app.ui.components.CategoryFolderSelector
import com.ironkey.app.ui.components.IronCard
import com.ironkey.app.ui.theme.IronColors
import java.security.SecureRandom

private fun buildRandomVaultPassword(length: Int = 20): String {
    val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#%^&*-_=+"
    val rng = SecureRandom()
    val sb = StringBuilder(length)
    for (i in 0 until length) {
        sb.append(alphabet[rng.nextInt(alphabet.length)])
    }
    return sb.toString()
}

@Composable
private fun EntryTypeRegularButton(
    type: EntryType,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val icon = when (type) {
        EntryType.LOGIN -> Icons.Rounded.Key
        EntryType.CARD -> Icons.Rounded.CreditCard
        EntryType.NOTE -> Icons.Rounded.Description
        EntryType.IDENTITY -> Icons.Rounded.Badge
    }

    if (selected) {
        Button(
            onClick = onClick,
            modifier = modifier.height(44.dp),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = IronColors.CyanDim,
                contentColor = IronColors.CyanAccent
            ),
            border = BorderStroke(1.5.dp, IronColors.CyanAccent),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(type.label, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    } else {
        OutlinedButton(
            onClick = onClick,
            modifier = modifier.height(44.dp),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = IronColors.Carbon,
                contentColor = IronColors.Steel
            ),
            border = BorderStroke(1.dp, IronColors.TitaniumBorder),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(type.label, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryEditorScreen(
    existing: VaultEntry?,
    availableFolders: List<String> = emptyList(),
    preferredDefaultFolder: String = "Generale",
    onCreateFolder: (String) -> Unit = {},
    scannedTotpSecret: String?,
    scannedTotpIssuer: String?,
    onClearScannedTotp: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onSave: (VaultEntry) -> Unit,
    onCancel: () -> Unit
) {
    val initialParsedNotes = remember(existing) {
        ExtraFieldsCodec.parseNotesAndCustomFields(existing?.notes ?: "")
    }

    var selectedType by remember { mutableStateOf(existing?.entryType() ?: EntryType.LOGIN) }
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var username by remember { mutableStateOf(existing?.username ?: "") }
    var password by remember { mutableStateOf(existing?.password ?: "") }
    var showPassword by remember { mutableStateOf(false) }
    var url by remember { mutableStateOf(existing?.url ?: "") }
    var totpSecret by remember { mutableStateOf(existing?.totpSecret ?: "") }
    var totpIssuer by remember { mutableStateOf(existing?.totpIssuer ?: "") }
    var cardHolder by remember { mutableStateOf(existing?.cardHolder ?: "") }
    var cardNumber by remember { mutableStateOf(existing?.cardNumber ?: "") }
    var cardExpiry by remember { mutableStateOf(existing?.cardExpiry ?: "") }
    var cardCvv by remember { mutableStateOf(existing?.cardCvv ?: "") }
    var cardPin by remember { mutableStateOf(existing?.cardPin ?: "") }
    var documentNumber by remember { mutableStateOf(existing?.documentNumber ?: "") }
    var notes by remember { mutableStateOf(initialParsedNotes.plainNotes) }
    var customFields by remember { mutableStateOf(initialParsedNotes.customFields) }

    val initialCategory = remember(existing, preferredDefaultFolder) {
        val existingCat = existing?.category?.trim()
        if (!existingCat.isNullOrBlank()) {
            existingCat
        } else if (preferredDefaultFolder.isNotBlank() && !preferredDefaultFolder.equals("Tutte", ignoreCase = true)) {
            preferredDefaultFolder.trim()
        } else {
            "Generale"
        }
    }
    var category by remember { mutableStateOf(initialCategory) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(scannedTotpSecret, scannedTotpIssuer) {
        if (!scannedTotpSecret.isNullOrBlank()) {
            totpSecret = scannedTotpSecret
            if (!scannedTotpIssuer.isNullOrBlank() && totpIssuer.isBlank()) {
                totpIssuer = scannedTotpIssuer
            }
            if (title.isBlank() && !scannedTotpIssuer.isNullOrBlank()) {
                title = scannedTotpIssuer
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
                title = { Text(if (existing == null) "Nuova Credenziale" else "Modifica Elemento") },
                actions = {
                    TextButton(
                        onClick = {
                            if (title.isBlank()) {
                                errorMsg = "Inserisci un titolo"
                                return@TextButton
                            }
                            val finalCategory = category.trim().ifBlank { "Generale" }
                            val now = System.currentTimeMillis()
                            val updatedHistory = ExtraFieldsCodec.appendPasswordHistory(
                                existingJson = existing?.passwordHistoryJson ?: "[]",
                                oldPassword = existing?.password ?: "",
                                newPassword = password
                            )
                            val encodedNotes = ExtraFieldsCodec.encodeNotesAndCustomFields(notes, customFields)
                            val entry = VaultEntry(
                                id = existing?.id ?: java.util.UUID.randomUUID().toString(),
                                type = selectedType.name,
                                title = title.trim(),
                                username = username.trim(),
                                password = password,
                                url = url.trim(),
                                totpSecret = totpSecret.trim(),
                                totpIssuer = totpIssuer.trim(),
                                cardHolder = cardHolder.trim(),
                                cardNumber = cardNumber.trim(),
                                cardExpiry = cardExpiry.trim(),
                                cardCvv = cardCvv.trim(),
                                cardPin = cardPin.trim(),
                                documentNumber = documentNumber.trim(),
                                notes = encodedNotes,
                                category = finalCategory,
                                isFavorite = existing?.isFavorite ?: false,
                                passwordHistoryJson = updatedHistory,
                                createdAt = existing?.createdAt ?: now,
                                updatedAt = now,
                                deletedAt = existing?.deletedAt
                            )
                            onSave(entry)
                        }
                    ) {
                        Text("SALVA", color = IronColors.CyanAccent, fontWeight = FontWeight.Bold)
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
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EntryTypeRegularButton(
                        type = EntryType.LOGIN,
                        selected = selectedType == EntryType.LOGIN,
                        onClick = { selectedType = EntryType.LOGIN },
                        modifier = Modifier.weight(1f)
                    )
                    EntryTypeRegularButton(
                        type = EntryType.CARD,
                        selected = selectedType == EntryType.CARD,
                        onClick = { selectedType = EntryType.CARD },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EntryTypeRegularButton(
                        type = EntryType.NOTE,
                        selected = selectedType == EntryType.NOTE,
                        onClick = { selectedType = EntryType.NOTE },
                        modifier = Modifier.weight(1f)
                    )
                    EntryTypeRegularButton(
                        type = EntryType.IDENTITY,
                        selected = selectedType == EntryType.IDENTITY,
                        onClick = { selectedType = EntryType.IDENTITY },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            CategoryFolderSelector(
                selectedCategory = category,
                availableFolders = availableFolders,
                onSelectCategory = { category = it },
                onCreateAndSelectCategory = { newFolder ->
                    category = newFolder
                    onCreateFolder(newFolder)
                }
            )

            OutlinedTextField(
                value = title,
                onValueChange = { title = it; errorMsg = null },
                label = { Text("Titolo (es. Banca, Google, Amazon)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (selectedType != EntryType.LOGIN) {
                Text(
                    text = "I campi Login / Password / 2FA restano salvati sulla stessa voce e sono consultabili nei dettagli.",
                    style = MaterialTheme.typography.bodySmall,
                    color = IronColors.Steel
                )
            }

            when (selectedType) {
                EntryType.LOGIN -> {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Username o Email") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        password = buildRandomVaultPassword(20)
                                        showPassword = true
                                    }
                                ) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = "Genera password", tint = IronColors.CyanAccent)
                                }
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    Icon(
                                        if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "Mostra"
                                    )
                                }
                            }
                        }
                    )

                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("URL Sito Web / Dominio") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = totpSecret,
                        onValueChange = { totpSecret = it },
                        label = { Text("Chiave 2FA TOTP (Base32)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        trailingIcon = {
                            IconButton(onClick = onOpenQrScanner) {
                                Icon(Icons.Rounded.QrCodeScanner, contentDescription = "Scansiona QR 2FA", tint = IronColors.CyanAccent)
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = cardExpiry,
                            onValueChange = { cardExpiry = it },
                            label = { Text("Scadenza (MM/AA)") },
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
                        OutlinedTextField(
                            value = cardPin,
                            onValueChange = { cardPin = it },
                            label = { Text("PIN") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                EntryType.IDENTITY -> {
                    OutlinedTextField(
                        value = cardHolder,
                        onValueChange = { cardHolder = it },
                        label = { Text("Nome e Cognome") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = documentNumber,
                        onValueChange = { documentNumber = it },
                        label = { Text("Numero Documento / Codice Fiscale") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                EntryType.NOTE -> Unit
            }

            IronCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Campi Personalizzati (${customFields.size})", style = MaterialTheme.typography.titleSmall, color = IronColors.CyanAccent)
                        OutlinedButton(
                            onClick = {
                                customFields = customFields + CustomFieldItem(label = "", value = "", isSecret = true)
                            },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = IronColors.CyanAccent)
                            Spacer(Modifier.width(4.dp))
                            Text("Aggiungi Campo", color = IronColors.CyanAccent)
                        }
                    }

                    if (customFields.isEmpty()) {
                        Text(
                            "Aggiungi campi extra come IBAN, Codice PUK, Domanda Segreta o Codice Cliente.",
                            style = MaterialTheme.typography.bodySmall,
                            color = IronColors.Steel
                        )
                    } else {
                        customFields.forEachIndexed { index, field ->
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = field.label,
                                        onValueChange = { newLbl ->
                                            customFields = customFields.mapIndexed { i, item ->
                                                if (i == index) item.copy(label = newLbl) else item
                                            }
                                        },
                                        label = { Text("Etichetta (es. IBAN, PUK)") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            customFields = customFields.mapIndexed { i, item ->
                                                if (i == index) item.copy(isSecret = !item.isSecret) else item
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (field.isSecret) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                            contentDescription = "Campo segreto",
                                            tint = if (field.isSecret) IronColors.CyanAccent else IronColors.Steel
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            customFields = customFields.filterIndexed { i, _ -> i != index }
                                        }
                                    ) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Rimuovi campo", tint = IronColors.Crimson)
                                    }
                                }
                                OutlinedTextField(
                                    value = field.value,
                                    onValueChange = { newVal ->
                                        customFields = customFields.mapIndexed { i, item ->
                                            if (i == index) item.copy(value = newVal) else item
                                        }
                                    },
                                    label = { Text("Valore") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Note cifrate") },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )

            if (errorMsg != null) {
                Text(errorMsg!!, color = IronColors.Crimson, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

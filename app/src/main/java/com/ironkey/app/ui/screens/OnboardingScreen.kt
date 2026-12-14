package com.ironkey.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.ironkey.app.data.VaultSessionManager
import com.ironkey.app.ui.components.IronBrandBadge
import com.ironkey.app.ui.components.IronCard
import com.ironkey.app.ui.components.StrengthMeter
import com.ironkey.app.ui.theme.IronColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun OnboardingScreen(session: VaultSessionManager) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var isCreating by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    val validLength = password.length >= 10
    val matches = password.isNotEmpty() && password == confirm

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Spacer(Modifier.height(24.dp))
        IronBrandBadge(size = 72)
        Spacer(Modifier.height(20.dp))
        Text("IRONKEY", style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Vault offline cifrato · AES-256 + Argon2id",
            style = MaterialTheme.typography.bodySmall,
            color = IronColors.CyanAccent
        )
        Spacer(Modifier.height(28.dp))

        IronCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text("Crea la tua Master Password", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "È l'unica chiave per sbloccare il vault e i backup su Google Drive. Non esiste recupero remoto: conservala in modo sicuro.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(16.dp))

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; errorMsg = null },
                    label = { Text("Master Password (min. 10 caratteri)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Mostra"
                            )
                        }
                    }
                )
                Spacer(Modifier.height(12.dp))
                StrengthMeter(password = password)
                Spacer(Modifier.height(14.dp))

                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it; errorMsg = null },
                    label = { Text("Conferma Master Password") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)
                )

                if (errorMsg != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(errorMsg!!, color = IronColors.Crimson, style = MaterialTheme.typography.bodySmall)
                }

                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = {
                        if (!validLength) {
                            errorMsg = "Usa almeno 10 caratteri per la Master Password."
                            return@Button
                        }
                        if (!matches) {
                            errorMsg = "Le due password non coincidono."
                            return@Button
                        }
                        isCreating = true
                        val pwChars = password.toCharArray()
                        scope.launch {
                            val res = withContext(Dispatchers.Default) {
                                session.createNewVault(pwChars)
                            }
                            isCreating = false
                            res.onFailure { errorMsg = it.message ?: "Errore creazione vault" }
                        }
                    },
                    enabled = !isCreating && validLength && matches,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (isCreating) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = IronColors.Obsidian,
                            strokeWidth = 2.5.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Derivazione chiave Argon2id...", fontWeight = FontWeight.SemiBold)
                    } else {
                        Text("INIZIALIZZA VAULT", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

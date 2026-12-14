package com.ironkey.app.ui.screens

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.ironkey.app.data.VaultSessionManager
import com.ironkey.app.security.CryptoEngine
import com.ironkey.app.security.KeystoreManager
import com.ironkey.app.ui.components.IronBrandBadge
import com.ironkey.app.ui.components.IronCard
import com.ironkey.app.ui.theme.IronColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun LockScreen(
    activity: FragmentActivity,
    session: VaultSessionManager
) {
    val config by session.preferences.configFlow.collectAsState(initial = null)
    val pendingIncomingUri by session.incomingImportUri.collectAsState()
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var isUnlocking by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    val canUseBiometric = remember(config) {
        val cfg = config ?: return@remember false
        cfg.biometricEnabled &&
            !cfg.biometricWrappedDekB64.isNullOrBlank() &&
            !cfg.biometricWrappedIvB64.isNullOrBlank() &&
            BiometricManager.from(activity)
                .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
    }

    // Periodic reminder: ask Master Password if > 14 days elapsed
    val needsPeriodicMasterCheck = remember(config) {
        val last = config?.lastMasterAuthTimestamp ?: 0L
        last > 0L && (System.currentTimeMillis() - last) > 14L * 24 * 60 * 60 * 1000
    }

    fun launchBiometricPrompt() {
        val cfg = config ?: return
        val ivB64 = cfg.biometricWrappedIvB64 ?: return
        val cipher = try {
            KeystoreManager.getDecryptCipher(CryptoEngine.fromBase64(ivB64))
        } catch (_: Exception) {
            null
        }
        if (cipher == null) {
            errorMsg = "Chiave biometrica invalidata (nuova impronta rilevata). Usa la Master Password."
            scope.launch { session.preferences.clearBiometricSlot() }
            return
        }

        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val authedCipher = result.cryptoObject?.cipher ?: return
                    scope.launch {
                        isUnlocking = true
                        val res = withContext(Dispatchers.Default) {
                            session.unlockWithBiometricCipher(authedCipher)
                        }
                        isUnlocking = false
                        res.onFailure { errorMsg = it.message ?: "Errore sblocco biometrico" }
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                        errorCode != BiometricPrompt.ERROR_USER_CANCELED
                    ) {
                        errorMsg = errString.toString()
                    }
                }
            }
        )

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Sblocca IronKey")
            .setSubtitle("Autenticazione crittografica hardware")
            .setNegativeButtonText("Usa Master Password")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()

        prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(cipher))
    }

    LaunchedEffect(canUseBiometric, needsPeriodicMasterCheck) {
        if (canUseBiometric && !needsPeriodicMasterCheck) {
            launchBiometricPrompt()
        }
    }

    fun attemptMasterUnlock() {
        if (password.isBlank() || isUnlocking) return
        isUnlocking = true
        errorMsg = null
        val chars = password.toCharArray()
        scope.launch {
            val res = withContext(Dispatchers.Default) {
                session.unlockWithMasterPassword(chars)
            }
            isUnlocking = false
            res.onSuccess { password = "" }
                .onFailure { errorMsg = it.message ?: "Master Password errata" }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        IronBrandBadge(size = 76)
        Spacer(Modifier.height(18.dp))
        Text("IRONKEY", style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(4.dp))
        Text("VAULT BLOCCATO", style = MaterialTheme.typography.labelMedium, color = IronColors.Steel)
        Spacer(Modifier.height(28.dp))

        IronCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(20.dp)) {
                if (pendingIncomingUri != null) {
                    Text(
                        "File ricevuto da Google Drive / app esterna: sblocca il vault per importarlo subito.",
                        style = MaterialTheme.typography.bodySmall,
                        color = IronColors.CyanAccent
                    )
                    Spacer(Modifier.height(12.dp))
                }
                if (needsPeriodicMasterCheck) {
                    Text(
                        "Controllo periodico (14 giorni): inserisci la Master Password per mantenerla attiva nella memoria.",
                        style = MaterialTheme.typography.bodySmall,
                        color = IronColors.Amber
                    )
                    Spacer(Modifier.height(12.dp))
                }

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; errorMsg = null },
                    label = { Text("Master Password") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrect = false,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { attemptMasterUnlock() }),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Mostra"
                            )
                        }
                    }
                )

                if (errorMsg != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(errorMsg!!, color = IronColors.Crimson, style = MaterialTheme.typography.bodySmall)
                }

                Spacer(Modifier.height(18.dp))
                Button(
                    onClick = { attemptMasterUnlock() },
                    enabled = !isUnlocking && password.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (isUnlocking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = IronColors.Obsidian,
                            strokeWidth = 2.5.dp
                        )
                    } else {
                        Text("SBLOCCA", fontWeight = FontWeight.Bold)
                    }
                }

                if (canUseBiometric && !needsPeriodicMasterCheck) {
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { launchBiometricPrompt() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, IronColors.CyanAccent)
                    ) {
                        Icon(Icons.Rounded.Fingerprint, contentDescription = null, tint = IronColors.CyanAccent)
                        Spacer(Modifier.width(8.dp))
                        Text("Sblocca con Impronta", color = IronColors.CyanAccent)
                    }
                }
            }
        }
    }
}

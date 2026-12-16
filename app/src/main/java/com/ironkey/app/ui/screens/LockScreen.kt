package com.ironkey.app.ui.screens

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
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
    var pinInput by remember { mutableStateOf("") }
    var usePinMode by remember { mutableStateOf(false) }
    var didAutoSelectPin by remember { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }
    var isUnlocking by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    val canUsePin = remember(config) {
        val cfg = config ?: return@remember false
        cfg.pinEnabled && !cfg.pinWrappedDekB64.isNullOrBlank()
    }

    LaunchedEffect(canUsePin) {
        if (canUsePin && !didAutoSelectPin) {
            didAutoSelectPin = true
            usePinMode = true
        }
    }

    val canUseBiometric = remember(config) {
        val cfg = config ?: return@remember false
        cfg.biometricEnabled &&
            !cfg.biometricWrappedDekB64.isNullOrBlank() &&
            !cfg.biometricWrappedIvB64.isNullOrBlank() &&
            BiometricManager.from(activity)
                .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
    }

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
            errorMsg = "Chiave biometrica invalidata. Usa la Master Password."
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
            .setNegativeButtonText("Usa Password / PIN")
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

    fun attemptPinUnlock(rawPin: String) {
        if (rawPin.length != 6 || isUnlocking) return
        isUnlocking = true
        errorMsg = null
        val chars = rawPin.toCharArray()
        scope.launch {
            val res = withContext(Dispatchers.Default) {
                session.unlockWithQuickPin(chars)
            }
            isUnlocking = false
            res.onSuccess { pinInput = "" }
                .onFailure {
                    pinInput = ""
                    errorMsg = it.message ?: "PIN rapido errato"
                }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        IronBrandBadge(size = 76)
        Spacer(Modifier.height(16.dp))
        Text("IRONKEY", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(4.dp))
        Text("VAULT CIFRATO OFFLINE", style = MaterialTheme.typography.labelMedium, color = IronColors.CyanAccent)
        Spacer(Modifier.height(24.dp))

        IronCard(modifier = Modifier.fillMaxWidth(), borderColor = IronColors.TitaniumBorder) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (pendingIncomingUri != null) {
                    Surface(
                        color = IronColors.CyanDim,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "File ricevuto da Google Drive: sblocca per importarlo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = IronColors.CyanAccent,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (needsPeriodicMasterCheck) {
                    Text(
                        "Controllo periodico (14 giorni): conferma con la Master Password.",
                        style = MaterialTheme.typography.bodySmall,
                        color = IronColors.Amber
                    )
                }

                if (canUsePin && !needsPeriodicMasterCheck) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = usePinMode,
                            onClick = { usePinMode = true; errorMsg = null },
                            label = { Text("PIN Rapido (6 cifre)") },
                            leadingIcon = { Icon(Icons.Rounded.Dialpad, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.weight(1f),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = IronColors.CyanDim,
                                selectedLabelColor = IronColors.CyanAccent,
                                selectedLeadingIconColor = IronColors.CyanAccent
                            )
                        )
                        FilterChip(
                            selected = !usePinMode,
                            onClick = { usePinMode = false; errorMsg = null },
                            label = { Text("Master Password") },
                            leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.weight(1f),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = IronColors.CyanDim,
                                selectedLabelColor = IronColors.CyanAccent,
                                selectedLeadingIconColor = IronColors.CyanAccent
                            )
                        )
                    }
                }

                if (canUsePin && usePinMode && !needsPeriodicMasterCheck) {
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { incoming ->
                            val digits = incoming.filter { it.isDigit() }.take(6)
                            pinInput = digits
                            errorMsg = null
                            if (digits.length == 6) {
                                attemptPinUnlock(digits)
                            }
                        },
                        label = { Text("Inserisci PIN a 6 cifre") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = LocalTextStyle.current.copy(
                            fontFamily = FontFamily.Monospace,
                            textAlign = TextAlign.Center
                        ),
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.NumberPassword,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { attemptPinUnlock(pinInput) })
                    )

                    Button(
                        onClick = { attemptPinUnlock(pinInput) },
                        enabled = !isUnlocking && pinInput.length == 6,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (isUnlocking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = IronColors.Obsidian,
                                strokeWidth = 2.5.dp
                            )
                        } else {
                            Text("SBLOCCA CON PIN", fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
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

                    Button(
                        onClick = { attemptMasterUnlock() },
                        enabled = !isUnlocking && password.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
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
                }

                if (errorMsg != null) {
                    Text(errorMsg!!, color = IronColors.Crimson, style = MaterialTheme.typography.bodySmall)
                }

                if (canUseBiometric && !needsPeriodicMasterCheck) {
                    OutlinedButton(
                        onClick = { launchBiometricPrompt() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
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

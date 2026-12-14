package com.ironkey.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.ironkey.app.security.TotpConfig
import com.ironkey.app.security.TotpGenerator
import com.ironkey.app.ui.theme.IronColors
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QrScannerScreen(
    onTotpScanned: (TotpConfig) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var statusError by remember { mutableStateOf<String?>(null) }
    var showManualDialog by remember { mutableStateOf(false) }
    val scannedFlag = remember { AtomicBoolean(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("Impossibile aprire l'immagine")
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                var sample = 1
                while (opts.outWidth / sample > 1600 || opts.outHeight / sample > 1600) {
                    sample *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
                    ?: error("Immagine non valida")
                val w = bmp.width
                val h = bmp.height
                val pixels = IntArray(w * h)
                bmp.getPixels(pixels, 0, w, 0, 0, w, h)
                bmp.recycle()

                val source = RGBLuminanceSource(w, h, pixels)
                val reader = MultiFormatReader().apply {
                    setHints(
                        mapOf(
                            DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                            DecodeHintType.TRY_HARDER to true
                        )
                    )
                }
                val rawText = reader.decode(BinaryBitmap(HybridBinarizer(source))).text
                val parsed = TotpGenerator.parseOtpAuthUri(rawText)
                    ?: error("Il QR trovato non è un codice 2FA (otpauth://)")
                if (scannedFlag.compareAndSet(false, true)) {
                    onTotpScanned(parsed)
                }
            }.onFailure { err ->
                statusError = err.message ?: "Nessun QR 2FA valido trovato nell'immagine"
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) {
            runCatching { permissionLauncher.launch(Manifest.permission.CAMERA) }
        }
    }

    Scaffold(
        containerColor = IronColors.Obsidian,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = IronColors.Obsidian),
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Chiudi")
                    }
                },
                title = { Text("Scansiona QR 2FA (Offline)") }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.Center
        ) {
            if (hasPermission && cameraError == null) {
                val executor = remember { Executors.newSingleThreadExecutor() }
                DisposableEffect(Unit) {
                    onDispose {
                        runCatching { executor.shutdownNow() }
                    }
                }

                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        val previewView = PreviewView(ctx).apply {
                            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        }
                        runCatching {
                            val providerFuture = ProcessCameraProvider.getInstance(ctx)
                            providerFuture.addListener({
                                runCatching {
                                    val provider = providerFuture.get()
                                    val preview = Preview.Builder().build().also {
                                        it.setSurfaceProvider(previewView.surfaceProvider)
                                    }
                                    val reader = MultiFormatReader().apply {
                                        setHints(
                                            mapOf(
                                                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                                                DecodeHintType.TRY_HARDER to true
                                            )
                                        )
                                    }
                                    val analysis = ImageAnalysis.Builder()
                                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                        .build()
                                        .also { analyzer ->
                                            analyzer.setAnalyzer(executor) { imageProxy ->
                                                try {
                                                    if (!scannedFlag.get()) {
                                                        val rawText = decodeQrFromImageProxy(imageProxy, reader)
                                                        if (rawText != null) {
                                                            val parsed = TotpGenerator.parseOtpAuthUri(rawText)
                                                            if (parsed != null && scannedFlag.compareAndSet(false, true)) {
                                                                ContextCompat.getMainExecutor(ctx).execute {
                                                                    onTotpScanned(parsed)
                                                                }
                                                            }
                                                        }
                                                    }
                                                } catch (_: Throwable) {
                                                    // Ignore single-frame decode errors
                                                } finally {
                                                    runCatching { reader.reset() }
                                                    runCatching { imageProxy.close() }
                                                }
                                            }
                                        }

                                    provider.unbindAll()
                                    val selector = if (provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                                        CameraSelector.DEFAULT_BACK_CAMERA
                                    } else {
                                        CameraSelector.DEFAULT_FRONT_CAMERA
                                    }
                                    provider.bindToLifecycle(
                                        lifecycleOwner,
                                        selector,
                                        preview,
                                        analysis
                                    )
                                }.onFailure { err ->
                                    cameraError = err.message ?: "Fotocamera non disponibile"
                                }
                            }, ContextCompat.getMainExecutor(ctx))
                        }.onFailure { err ->
                            cameraError = err.message ?: "Errore avvio fotocamera"
                        }
                        previewView
                    }
                )

                Box(
                    modifier = Modifier
                        .size(240.dp)
                        .border(2.dp, IronColors.CyanAccent, RoundedCornerShape(20.dp))
                )
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(24.dp)
                ) {
                    Text(
                        text = cameraError ?: "Permesso fotocamera non concesso.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(12.dp))
                    if (!hasPermission) {
                        Button(onClick = {
                            runCatching { permissionLauncher.launch(Manifest.permission.CAMERA) }
                        }) {
                            Text("Concedi Fotocamera")
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.78f))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (statusError != null) {
                    Text(
                        text = statusError!!,
                        color = IronColors.Crimson,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            statusError = null
                            runCatching { imagePickerLauncher.launch("image/*") }.onFailure { statusError = "Nessuna galleria disponibile sul dispositivo" }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Rounded.Image, contentDescription = null, tint = IronColors.CyanAccent)
                        Spacer(Modifier.width(6.dp))
                        Text("QR da Galleria", color = IronColors.CyanAccent)
                    }
                    OutlinedButton(
                        onClick = {
                            statusError = null
                            showManualDialog = true
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Rounded.Keyboard, contentDescription = null, tint = IronColors.Ivory)
                        Spacer(Modifier.width(6.dp))
                        Text("Chiave Manuale", color = IronColors.Ivory)
                    }
                }
            }
        }
    }

    if (showManualDialog) {
        var accountName by remember { mutableStateOf("") }
        var secretKey by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showManualDialog = false },
            title = { Text("Inserisci Chiave 2FA") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = accountName,
                        onValueChange = { accountName = it },
                        label = { Text("Nome servizio (es. Google)") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = secretKey,
                        onValueChange = { secretKey = it; err = null },
                        label = { Text("Chiave segreta Base32 o link otpauth://") },
                        singleLine = true
                    )
                    if (err != null) {
                        Text(err!!, color = IronColors.Crimson, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val trimmed = secretKey.trim()
                    if (trimmed.isEmpty()) {
                        err = "Inserisci la chiave segreta"
                        return@TextButton
                    }
                    val parsed = if (trimmed.startsWith("otpauth://", ignoreCase = true)) {
                        TotpGenerator.parseOtpAuthUri(trimmed)
                    } else {
                        val cleanSecret = trimmed.uppercase().replace(" ", "").replace("-", "")
                        if (TotpGenerator.decodeBase32(cleanSecret).isEmpty()) null
                        else TotpConfig(
                            secret = cleanSecret,
                            issuer = accountName.trim().ifBlank { "Account 2FA" }
                        )
                    }
                    if (parsed == null) {
                        err = "Chiave Base32 non valida"
                    } else {
                        showManualDialog = false
                        if (scannedFlag.compareAndSet(false, true)) {
                            onTotpScanned(parsed)
                        }
                    }
                }) {
                    Text("AGGIUNGI", color = IronColors.CyanAccent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showManualDialog = false }) {
                    Text("Annulla")
                }
            }
        )
    }
}

private fun decodeQrFromImageProxy(imageProxy: ImageProxy, reader: MultiFormatReader): String? {
    val plane = imageProxy.planes.firstOrNull() ?: return null
    val width = imageProxy.width
    val height = imageProxy.height
    if (width <= 0 || height <= 0) return null

    val rowStride = plane.rowStride
    val pixelStride = plane.pixelStride
    val buffer = plane.buffer
    buffer.rewind()
    val totalRemaining = buffer.remaining()
    if (totalRemaining <= 0) return null

    val yBytes = ByteArray(width * height)
    if (pixelStride == 1 && rowStride == width && totalRemaining >= width * height) {
        buffer.get(yBytes, 0, width * height)
    } else {
        val rowBuf = ByteArray(rowStride)
        for (r in 0 until height) {
            val pos = r * rowStride
            if (pos >= totalRemaining) break
            buffer.position(pos)
            val toRead = minOf(rowStride, totalRemaining - pos)
            buffer.get(rowBuf, 0, toRead)
            if (pixelStride == 1) {
                val copyLen = minOf(width, toRead)
                System.arraycopy(rowBuf, 0, yBytes, r * width, copyLen)
            } else {
                for (c in 0 until width) {
                    val srcIdx = c * pixelStride
                    if (srcIdx < toRead) {
                        yBytes[r * width + c] = rowBuf[srcIdx]
                    }
                }
            }
        }
    }

    val source = PlanarYUVLuminanceSource(yBytes, width, height, 0, 0, width, height, false)
    return runCatching {
        reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text
    }.getOrNull()
}

package com.ironkey.app.ui.components

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.ironkey.app.ui.theme.IronColors
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class PickerFilterMode(val title: String, val extensions: Set<String>) {
    BACKUP(
        "Seleziona Backup IronKey",
        setOf("html", "htm", "ironkey", "json")
    ),
    SPREADSHEET(
        "Seleziona File Excel / CSV",
        setOf("xlsx", "xls", "ods", "csv", "tsv", "txt")
    )
}

data class PickableFileItem(
    val name: String,
    val subtitle: String,
    val uri: Uri,
    val isDirectory: Boolean = false,
    val directoryFile: File? = null,
    val modifiedAt: Long = 0L
)

@Composable
fun BuiltInFilePickerDialog(
    mode: PickerFilterMode,
    onBeforeExternalPicker: () -> Unit,
    onFileSelected: (Uri) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val rootStorage = remember { Environment.getExternalStorageDirectory() }
    val defaultDir = remember {
        val dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (dl != null && dl.exists()) dl else rootStorage
    }

    var currentDir by remember { mutableStateOf<File?>(defaultDir) }
    var showAllFiles by remember { mutableStateOf(false) }
    var refreshTrigger by remember { mutableIntStateOf(0) }
    var showDriveGuideCard by remember { mutableStateOf(false) }

    var hasAllFilesAccess by remember {
        mutableStateOf(checkStoragePermission(context))
    }

    val legacyPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAllFilesAccess = granted || checkStoragePermission(context)
        refreshTrigger++
    }

    val externalPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        if (uri != null) {
            onFileSelected(uri)
        }
    }

    fun launchGoogleDriveOrExternalApp() {
        onBeforeExternalPicker()

        val candidates = listOf(
            // 1. Direct system DocumentsUI (includes Google Drive provider when enabled)
            Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                type = "*/*"
                addCategory(Intent.CATEGORY_OPENABLE)
            },
            // 2. Standard GET_CONTENT without chooser wrapper
            Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "*/*"
                addCategory(Intent.CATEGORY_OPENABLE)
            },
            // 3. Direct Google Drive picker intent
            Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "*/*"
                setPackage("com.google.android.apps.docs")
            },
            Intent(Intent.ACTION_PICK).apply {
                setPackage("com.google.android.apps.docs")
            }
        )

        for (intent in candidates) {
            val ok = runCatching {
                externalPickerLauncher.launch(intent)
            }.isSuccess
            if (ok) return
        }

        // System cloud picker (DocumentsUI) is disabled on this phone:
        // show guide to share/open directly from Google Drive app into IronKey!
        showDriveGuideCard = true
    }

    fun openGoogleDriveApp() {
        onBeforeExternalPicker()
        val driveIntent = context.packageManager.getLaunchIntentForPackage("com.google.android.apps.docs")
        if (driveIntent != null) {
            driveIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(driveIntent) }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasAllFilesAccess = checkStoragePermission(context)
                refreshTrigger++
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R && !hasAllFilesAccess) {
            runCatching { legacyPermLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE) }
        }
    }

    val items = remember(currentDir, showAllFiles, refreshTrigger, hasAllFilesAccess) {
        loadPickableItems(
            context = context,
            dir = currentDir,
            allowedExts = if (showAllFiles) emptySet() else mode.extensions
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(mode.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = currentDir?.absolutePath?.removePrefix("/storage/emulated/0")
                        ?.ifEmpty { "/Memoria Interna" } ?: "Memoria / Download",
                    style = MaterialTheme.typography.bodySmall,
                    color = IronColors.CyanAccent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 260.dp, max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { launchGoogleDriveOrExternalApp() },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, IronColors.CyanAccent)
                ) {
                    Icon(Icons.Rounded.CloudDownload, contentDescription = null, tint = IronColors.CyanAccent)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Sfoglia su Google Drive / Altre App",
                        color = IronColors.CyanAccent,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (showDriveGuideCard) {
                    Surface(
                        color = IronColors.Slate,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, IronColors.CyanAccent),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "Importa direttamente dall'app Google Drive:",
                                style = MaterialTheme.typography.titleSmall,
                                color = IronColors.CyanAccent
                            )
                            Text(
                                "Sul tuo telefono il selettore cloud di sistema è disattivato. Apri Google Drive, tocca i 3 puntini (⋮) accanto al file Excel o al backup, scegli 'Invia una copia' (oppure 'Apri con') e seleziona IronKey.",
                                style = MaterialTheme.typography.bodySmall,
                                color = IronColors.Ivory
                            )
                            val hasDriveApp = remember {
                                context.packageManager.getLaunchIntentForPackage("com.google.android.apps.docs") != null
                            }
                            if (hasDriveApp) {
                                Button(
                                    onClick = { openGoogleDriveApp() },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text("Apri App Google Drive", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = currentDir?.name.equals("Download", ignoreCase = true),
                        onClick = {
                            currentDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                        },
                        label = { Text("Download") }
                    )
                    FilterChip(
                        selected = currentDir?.name.equals("Documents", ignoreCase = true),
                        onClick = {
                            currentDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
                        },
                        label = { Text("Documenti") }
                    )
                    FilterChip(
                        selected = currentDir == rootStorage,
                        onClick = { currentDir = rootStorage },
                        label = { Text("Radice") }
                    )
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !hasAllFilesAccess) {
                    Surface(
                        color = IronColors.CyanDim,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "Per leggere file locali copiati dal PC in qualsiasi cartella, attiva 'Accesso a tutti i file':",
                                style = MaterialTheme.typography.bodySmall,
                                color = IronColors.Ivory
                            )
                            TextButton(
                                onClick = {
                                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                                        data = Uri.fromParts("package", context.packageName, null)
                                    }
                                    runCatching { context.startActivity(intent) }
                                        .onFailure {
                                            runCatching {
                                                context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                                            }
                                        }
                                },
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Text("Consenti Accesso ai File ->", color = IronColors.CyanAccent, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (currentDir != null && currentDir != rootStorage && currentDir?.parentFile != null) {
                        TextButton(
                            onClick = { currentDir = currentDir?.parentFile },
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Icon(Icons.Rounded.ArrowUpward, contentDescription = null, tint = IronColors.CyanAccent)
                            Spacer(Modifier.width(4.dp))
                            Text("Cartella superiore", color = IronColors.CyanAccent)
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }

                    TextButton(
                        onClick = { showAllFiles = !showAllFiles },
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Text(
                            if (showAllFiles) "Filtra estensioni" else "Mostra tutti i file",
                            color = IronColors.Steel
                        )
                    }
                }

                if (items.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Nessun file locale trovato qui.\nPuoi anche inviare il file direttamente da Google Drive -> Invia una copia -> IronKey.",
                            style = MaterialTheme.typography.bodySmall,
                            color = IronColors.Steel
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(items) { item ->
                            IronCard(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    if (item.isDirectory && item.directoryFile != null) {
                                        currentDir = item.directoryFile
                                    } else {
                                        onFileSelected(item.uri)
                                    }
                                }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (item.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Description,
                                        contentDescription = null,
                                        tint = if (item.isDirectory) IronColors.Amber else IronColors.CyanAccent
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = item.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = item.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = IronColors.Steel
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Annulla", color = IronColors.Steel)
            }
        }
    )
}

private fun checkStoragePermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
    }
}

private fun loadPickableItems(
    context: Context,
    dir: File?,
    allowedExts: Set<String>
): List<PickableFileItem> {
    val result = mutableListOf<PickableFileItem>()
    val seenNames = HashSet<String>()
    val dateFmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ITALY)

    if (dir != null && dir.exists() && dir.canRead()) {
        val children = dir.listFiles() ?: emptyArray()
        val folders = children.filter { it.isDirectory && !it.name.startsWith(".") }
            .sortedBy { it.name.lowercase() }
        for (folder in folders) {
            result.add(
                PickableFileItem(
                    name = folder.name,
                    subtitle = "Cartella",
                    uri = Uri.fromFile(folder),
                    isDirectory = true,
                    directoryFile = folder
                )
            )
        }

        val files = children.filter { it.isFile && !it.name.startsWith(".") }
            .sortedByDescending { it.lastModified() }
        for (file in files) {
            val ext = file.extension.lowercase()
            if (allowedExts.isEmpty() || ext in allowedExts) {
                seenNames.add(file.name)
                val sizeKb = (file.length() / 1024L).coerceAtLeast(1L)
                result.add(
                    PickableFileItem(
                        name = file.name,
                        subtitle = "${sizeKb} KB · ${dateFmt.format(Date(file.lastModified()))}",
                        uri = Uri.fromFile(file),
                        modifiedAt = file.lastModified()
                    )
                )
            }
        }
    }

    if (dir == null || dir.name.equals("Download", ignoreCase = true)) {
        val urisToQuery = listOf(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            MediaStore.Files.getContentUri("external")
        )
        for (baseUri in urisToQuery) {
            runCatching {
                val projection = arrayOf(
                    MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.DATE_MODIFIED
                )
                context.contentResolver.query(
                    baseUri,
                    projection,
                    null,
                    null,
                    "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                    val dateCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)

                    while (cursor.moveToNext() && result.size < 150) {
                        val name = cursor.getString(nameCol) ?: continue
                        if (name in seenNames) continue
                        val ext = name.substringAfterLast('.', "").lowercase()
                        if (allowedExts.isEmpty() || ext in allowedExts) {
                            seenNames.add(name)
                            val id = cursor.getLong(idCol)
                            val sizeKb = (cursor.getLong(sizeCol) / 1024L).coerceAtLeast(1L)
                            val modMs = cursor.getLong(dateCol) * 1000L
                            val contentUri = ContentUris.withAppendedId(baseUri, id)
                            result.add(
                                PickableFileItem(
                                    name = name,
                                    subtitle = "${sizeKb} KB · ${dateFmt.format(Date(modMs))}",
                                    uri = contentUri,
                                    modifiedAt = modMs
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    return result
}

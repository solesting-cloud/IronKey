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
        "Importa Backup IronKey",
        setOf("ironkey")
    ),
    SPREADSHEET(
        "Importa File Excel / CSV / Preferiti",
        setOf("xlsx", "xls", "ods", "csv", "tsv", "txt", "html", "htm", "zip")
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
    onLaunchGoogleDrivePicker: (Boolean) -> Boolean,
    onLaunchSystemPicker: (Boolean) -> Boolean,
    onBeforeOpenExternalApp: () -> Unit,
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
    var showDriveFallbackCard by remember { mutableStateOf(false) }
    var localFallbackNotice by remember { mutableStateOf<String?>(null) }

    var hasAllFilesAccess by remember {
        mutableStateOf(checkStoragePermission(context))
    }

    val legacyPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAllFilesAccess = granted || checkStoragePermission(context)
        refreshTrigger++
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

    fun openGoogleDriveApp() {
        onBeforeOpenExternalApp()
        val driveIntent = context.packageManager.getLaunchIntentForPackage("com.google.android.apps.docs")
        if (driveIntent != null) {
            driveIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(driveIntent) }
        }
    }

    fun openSystemFilesAppSettings() {
        onBeforeOpenExternalApp()
        val pkgs = listOf("com.google.android.documentsui", "com.android.documentsui")
        for (pkg in pkgs) {
            val infoIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", pkg, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(infoIntent) }.isSuccess) return
        }
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(mode.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = if (mode == PickerFilterMode.BACKUP) "Mostra solo file .ironkey (o tocca Tutti i file)" else "Tocca un file qui sotto oppure scegli da Google Drive",
                    style = MaterialTheme.typography.bodySmall,
                    color = IronColors.CyanAccent
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 300.dp, max = 500.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Iron3DButton(
                        text = "Google Drive",
                        icon = Icons.Rounded.CloudDownload,
                        isPrimary = true,
                        accentColor = IronColors.CyanAccent,
                        onClick = {
                            localFallbackNotice = null
                            val launched = onLaunchGoogleDrivePicker(showAllFiles)
                            if (!launched) {
                                showDriveFallbackCard = true
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    Iron3DButton(
                        text = "App File",
                        icon = Icons.Rounded.FolderOpen,
                        isPrimary = false,
                        accentColor = IronColors.CyanAccent,
                        onClick = {
                            showDriveFallbackCard = false
                            val launched = onLaunchSystemPicker(showAllFiles)
                            if (!launched) {
                                // Smoothly stay inside IronKey's built-in phone folder browser!
                                currentDir = rootStorage
                                localFallbackNotice = "Usa il navigatore cartelle integrato qui sotto (Download / Documenti / Memoria Interna)."
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                if (showDriveFallbackCard) {
                    Surface(
                        color = IronColors.Slate,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, IronColors.CyanAccent),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Importazione da Google Drive",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = IronColors.CyanAccent
                                )
                                IconButton(
                                    onClick = { showDriveFallbackCard = false },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Chiudi", tint = IronColors.Steel)
                                }
                            }
                            Text(
                                "Su questo telefono il selettore cloud di Android (app 'File') è disattivato.\n\n" +
                                    "Per importare da Drive in 2 secondi:\n" +
                                    "1. Apri Google Drive qui sotto\n" +
                                    "2. Tocca i 3 puntini (⋮) accanto al file .ironkey (NON aprire anteprime web!)\n" +
                                    "3. Tocca 'Invia una copia' -> IronKey",
                                style = MaterialTheme.typography.bodySmall,
                                color = IronColors.Ivory
                            )
                            val hasDriveApp = remember {
                                context.packageManager.getLaunchIntentForPackage("com.google.android.apps.docs") != null
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (hasDriveApp) {
                                    Iron3DButton(
                                        text = "Apri Google Drive",
                                        icon = Icons.Rounded.OpenInNew,
                                        isPrimary = true,
                                        onClick = { openGoogleDriveApp() },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Iron3DButton(
                                    text = "Attiva app File",
                                    icon = Icons.Rounded.Settings,
                                    isPrimary = false,
                                    onClick = { openSystemFilesAppSettings() },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                if (localFallbackNotice != null) {
                    Text(
                        text = localFallbackNotice!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = IronColors.Amber
                    )
                }

                HorizontalDivider(color = IronColors.TitaniumBorder)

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
                        label = { Text("Memoria") }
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
                                "Per sfogliare tutte le cartelle del telefono e vedere i file scaricati:",
                                style = MaterialTheme.typography.bodySmall,
                                color = IronColors.Ivory
                            )
                            TextButton(
                                onClick = {
                                    onBeforeOpenExternalApp()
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
                                Text("Consenti Accesso a Tutti i File ->", color = IronColors.CyanAccent, fontWeight = FontWeight.Bold)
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
                        Text(
                            text = currentDir?.absolutePath?.removePrefix("/storage/emulated/0")
                                ?.ifEmpty { "/Memoria Interna" } ?: "File Locali",
                            style = MaterialTheme.typography.labelMedium,
                            color = IronColors.Steel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    TextButton(
                        onClick = { showAllFiles = !showAllFiles },
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Text(
                            if (showAllFiles) (if (mode == PickerFilterMode.BACKUP) "Solo .ironkey" else "Solo compatibili") else "Tutti i file",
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
                            text = "Nessun file trovato in questa cartella.\nCambia cartella sopra (Download / Documenti / Memoria) oppure tocca 'Google Drive'.",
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

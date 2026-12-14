package com.ironkey.app.security

import android.content.Context
import android.net.Uri
import android.util.Xml
import com.ironkey.app.data.EntryType
import com.ironkey.app.data.VaultEntry
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipInputStream

/**
 * Portable .ironkey encrypted container format (v1) + universal Excel (.xlsx, .xls, .ods, Google Sheets, HTML-xls) & CSV importer.
 */
object BackupManager {

    private const val FORMAT_VERSION = 1
    private const val EXPORT_PBKDF2_ITERATIONS = 310_000

    fun buildEncryptedVaultBytes(
        entries: List<VaultEntry>,
        masterPassword: CharArray
    ): ByteArray {
        val entriesJson = JSONArray()
        for (e in entries) {
            entriesJson.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("type", e.type)
                    put("title", e.title)
                    put("username", e.username)
                    put("password", e.password)
                    put("url", e.url)
                    put("totpSecret", e.totpSecret)
                    put("totpIssuer", e.totpIssuer)
                    put("cardHolder", e.cardHolder)
                    put("cardNumber", e.cardNumber)
                    put("cardExpiry", e.cardExpiry)
                    put("cardCvv", e.cardCvv)
                    put("cardPin", e.cardPin)
                    put("documentNumber", e.documentNumber)
                    put("notes", e.notes)
                    put("category", e.category)
                    put("isFavorite", e.isFavorite)
                    put("passwordHistoryJson", e.passwordHistoryJson)
                    put("createdAt", e.createdAt)
                    put("updatedAt", e.updatedAt)
                }
            )
        }

        val payloadObj = JSONObject().apply {
            put("app", "IronKey")
            put("exportedAt", System.currentTimeMillis())
            put("entries", entriesJson)
        }

        val plaintext = payloadObj.toString().toByteArray(Charsets.UTF_8)
        val salt = CryptoEngine.randomBytes(16)
        val key = CryptoEngine.deriveKeyPbkdf2(masterPassword, salt, EXPORT_PBKDF2_ITERATIONS)
        val encrypted = try {
            CryptoEngine.encryptAesGcm(plaintext, key)
        } finally {
            CryptoEngine.wipe(key)
            CryptoEngine.wipe(plaintext)
        }

        val container = JSONObject().apply {
            put("format", "ironkey-vault")
            put("version", FORMAT_VERSION)
            put("kdf", "PBKDF2-SHA256")
            put("iterations", EXPORT_PBKDF2_ITERATIONS)
            put("cipher", "AES-256-GCM")
            put("salt", CryptoEngine.toBase64(salt))
            put("iv", CryptoEngine.toBase64(encrypted.iv))
            put("ciphertext", CryptoEngine.toBase64(encrypted.ciphertext))
        }

        return container.toString(2).toByteArray(Charsets.UTF_8)
    }

    fun exportToCacheFile(
        context: Context,
        entries: List<VaultEntry>,
        masterPassword: CharArray
    ): Result<File> = runCatching {
        val outBytes = buildEncryptedVaultBytes(entries, masterPassword)
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val outFile = File(exportDir, "ironkey_vault.ironkey")
        FileOutputStream(outFile).use { fos ->
            fos.write(outBytes)
            fos.flush()
        }
        outFile
    }

    fun exportToUri(
        context: Context,
        uri: Uri,
        entries: List<VaultEntry>,
        masterPassword: CharArray
    ): Result<Int> = runCatching {
        val outBytes = buildEncryptedVaultBytes(entries, masterPassword)

        val pfd = runCatching {
            context.contentResolver.openFileDescriptor(uri, "w")
        }.getOrNull() ?: runCatching {
            context.contentResolver.openFileDescriptor(uri, "rw")
        }.getOrNull()

        if (pfd != null) {
            pfd.use { descriptor ->
                FileOutputStream(descriptor.fileDescriptor).use { fos ->
                    fos.write(outBytes)
                    fos.flush()
                }
            }
        } else {
            val stream = context.contentResolver.openOutputStream(uri)
                ?: error("Il provider selezionato non consente la scrittura diretta. Usa 'Salva su Google Drive'.")
            stream.use { out ->
                out.write(outBytes)
                out.flush()
            }
        }

        entries.size
    }

    fun importFromUri(
        context: Context,
        uri: Uri,
        backupPassword: CharArray
    ): Result<List<VaultEntry>> = runCatching {
        val raw = readAllBytesFromUri(context, uri).toString(Charsets.UTF_8)
        val container = JSONObject(raw)
        require(container.optString("format") == "ironkey-vault") {
            "Formato file non valido (atteso file .ironkey)"
        }

        val iterations = container.optInt("iterations", CryptoEngine.PBKDF2_ITERATIONS)
        val salt = CryptoEngine.fromBase64(container.getString("salt"))
        val iv = CryptoEngine.fromBase64(container.getString("iv"))
        val ciphertext = CryptoEngine.fromBase64(container.getString("ciphertext"))

        val key = CryptoEngine.deriveKeyPbkdf2(backupPassword, salt, iterations)
        val plaintext = try {
            CryptoEngine.decryptAesGcm(ciphertext, iv, key)
        } finally {
            CryptoEngine.wipe(key)
        }

        val payload = JSONObject(plaintext.toString(Charsets.UTF_8))
        CryptoEngine.wipe(plaintext)

        val arr = payload.getJSONArray("entries")
        val list = mutableListOf<VaultEntry>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            list.add(
                VaultEntry(
                    id = o.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                    type = o.optString("type", EntryType.LOGIN.name),
                    title = o.optString("title", "Senza titolo"),
                    username = o.optString("username", ""),
                    password = o.optString("password", ""),
                    url = o.optString("url", ""),
                    totpSecret = o.optString("totpSecret", ""),
                    totpIssuer = o.optString("totpIssuer", ""),
                    cardHolder = o.optString("cardHolder", ""),
                    cardNumber = o.optString("cardNumber", ""),
                    cardExpiry = o.optString("cardExpiry", ""),
                    cardCvv = o.optString("cardCvv", ""),
                    cardPin = o.optString("cardPin", ""),
                    documentNumber = o.optString("documentNumber", ""),
                    notes = o.optString("notes", ""),
                    category = o.optString("category", "Generale"),
                    isFavorite = o.optBoolean("isFavorite", false),
                    passwordHistoryJson = o.optString("passwordHistoryJson", "[]"),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                    updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                    deletedAt = null
                )
            )
        }
        list
    }

    private fun readAllBytesFromUri(context: Context, uri: Uri): ByteArray {
        val resolver = context.contentResolver
        val mime = runCatching { resolver.getType(uri) }.getOrNull() ?: ""

        // 1. Native Google Sheet selected from Google Drive
        if (mime == "application/vnd.google-apps.spreadsheet") {
            val afd = runCatching {
                resolver.openTypedAssetFileDescriptor(
                    uri,
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    null
                )
            }.getOrNull() ?: error("Impossibile esportare il Foglio Google")
            afd.use { descriptor ->
                descriptor.createInputStream().use { input ->
                    return input.readBytes()
                }
            }
        }

        // 2. Standard InputStream (safely caught so fallback runs if OEM provider throws)
        val streamBytes = runCatching {
            resolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
        if (streamBytes != null) return streamBytes

        // 3. ParcelFileDescriptor fallback
        val pfdBytes = runCatching {
            resolver.openFileDescriptor(uri, "r")?.use { pfd ->
                java.io.FileInputStream(pfd.fileDescriptor).use { it.readBytes() }
            }
        }.getOrNull()
        if (pfdBytes != null) return pfdBytes

        error("Impossibile leggere il file dal percorso selezionato (URI: ${uri.authority ?: "sconosciuto"})")
    }

    /**
     * Universal spreadsheet importer:
     * - .xlsx (Excel 2007+ & Google Sheets)
     * - .ods (LibreOffice / OpenOffice Calc)
     * - .xls (Legacy Excel 97-2003 BIFF8 binary)
     * - HTML tables saved as .xls (<table...<tr>...<td>)
     * - XML Spreadsheet 2003 (<Row><Cell><Data>)
     * - .csv / .tsv / .txt (UTF-8 and Windows-1252/ISO-8859-1)
     */
    fun importSpreadsheetFromUri(context: Context, uri: Uri): Result<List<VaultEntry>> = runCatching {
        val bytes = readAllBytesFromUri(context, uri)
        require(bytes.isNotEmpty()) { "Il file selezionato è vuoto (0 byte)." }

        val isZip = bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte()

        val isLegacyOleXls = bytes.size >= 8 &&
            bytes[0] == 0xD0.toByte() &&
            bytes[1] == 0xCF.toByte() &&
            bytes[2] == 0x11.toByte() &&
            bytes[3] == 0xE0.toByte()

        val detectedFormat: String
        val rows: List<List<String>> = when {
            isZip -> {
                val zipEntries = listZipEntries(bytes)
                if (zipEntries.any { it.equals("content.xml", ignoreCase = true) }) {
                    detectedFormat = "OpenDocument (.ods)"
                    parseOdsRows(bytes)
                } else {
                    detectedFormat = "Excel (.xlsx)"
                    parseAllXlsxSheets(bytes)
                }
            }
            isLegacyOleXls -> {
                detectedFormat = "Excel 97-2003 (.xls)"
                parseLegacyXlsRows(bytes)
            }
            else -> {
                val text = decodeTextSmart(bytes)
                val trimmedStart = text.trimStart().take(600).lowercase()
                when {
                    trimmedStart.contains("<html") || trimmedStart.contains("<table") || trimmedStart.contains("<tr") -> {
                        detectedFormat = "Tabella HTML (.xls)"
                        parseHtmlTableRows(text)
                    }
                    trimmedStart.contains("<workbook") || trimmedStart.contains("<worksheet") -> {
                        detectedFormat = "Excel XML 2003"
                        parseXml2003SpreadsheetRows(text)
                    }
                    else -> {
                        detectedFormat = "CSV / Testo"
                        parseCsvRows(text)
                    }
                }
            }
        }

        val entries = mapRowsToVaultEntries(rows)
        if (entries.isEmpty()) {
            val nonBlankRows = rows.filter { r -> r.any { it.isNotBlank() } }
            val sample = nonBlankRows.firstOrNull()?.take(4)?.joinToString(" | ") ?: "nessuna riga"
            error(
                "Formato rilevato: $detectedFormat (${nonBlankRows.size} righe lette, prima riga: "$sample"), " +
                    "ma nessuna credenziale valida estratta. Assicurati di avere almeno 2 colonne (es. Servizio e Password)."
            )
        }
        entries
    }

    private fun listZipEntries(zipBytes: ByteArray): List<String> {
        val names = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                names.add(entry.name.trimStart('/'))
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return names
    }

    private fun decodeTextSmart(bytes: ByteArray): String {
        val start = if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) 3 else 0

        return try {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes, start, bytes.size - start)).toString()
        } catch (_: CharacterCodingException) {
            String(bytes, start, bytes.size - start, Charsets.ISO_8859_1)
        }
    }

    private fun mapRowsToVaultEntries(rawRows: List<List<String>>): List<VaultEntry> {
        val rows = rawRows.filter { row -> row.any { it.isNotBlank() } }
        if (rows.isEmpty()) return emptyList()

        val titleKeys = setOf(
            "name", "title", "titolo", "servizio", "service", "account",
            "piattaforma", "portale", "descrizione", "voce", "app", "sito/servizio", "nome", "banca", "ente"
        )
        val urlKeys = setOf(
            "url", "login_uri", "website", "sito", "sito web", "link",
            "indirizzo", "web", "dominio", "pagina", "indirizzo web", "www"
        )
        val userKeys = setOf(
            "username", "login_username", "email", "e-mail", "mail", "utente",
            "nome utente", "user", "login", "id", "codice utente", "account utente", "utenza", "user id"
        )
        val passKeys = setOf(
            "password", "login_password", "pass", "pwd", "psw", "chiave",
            "parola d'ordine", "segreto", "codice", "pin", "passw", "pw"
        )
        val noteKeys = setOf(
            "note", "notes", "annotazioni", "commenti", "dettagli", "altro", "info", "extra", "osservazioni"
        )
        val catKeys = setOf(
            "category", "categoria", "cartella", "folder", "gruppo", "tipo"
        )
        val totpKeys = setOf("login_totp", "totp", "2fa", "otp")

        // Scan the first 6 non-empty rows to find the header row (skips decorative title banners)
        var headerRowIndex = -1
        var idxTitle = -1
        var idxUrl = -1
        var idxUser = -1
        var idxPass = -1
        var idxNote = -1
        var idxCat = -1
        var idxTotp = -1

        for (rIdx in 0 until rows.size.coerceAtMost(6)) {
            val candidate = rows[rIdx].map {
                it.removePrefix("\uFEFF").lowercase().trim()
            }
            val t = candidate.indexOfFirst { it in titleKeys }
            val u = candidate.indexOfFirst { it in urlKeys }
            val us = candidate.indexOfFirst { it in userKeys }
            val p = candidate.indexOfFirst { it in passKeys }
            val matchCount = listOf(t, u, us, p).count { it >= 0 }
            if (matchCount >= 2 || (matchCount == 1 && (p >= 0 || us >= 0))) {
                headerRowIndex = rIdx
                idxTitle = t
                idxUrl = u
                idxUser = us
                idxPass = p
                idxNote = candidate.indexOfFirst { it in noteKeys }
                idxCat = candidate.indexOfFirst { it in catKeys }
                idxTotp = candidate.indexOfFirst { it in totpKeys }
                break
            }
        }

        val hasHeader = headerRowIndex >= 0
        val startIndex = if (hasHeader) headerRowIndex + 1 else 0

        val entries = mutableListOf<VaultEntry>()
        for (i in startIndex until rows.size) {
            val cols = rows[i]
            fun col(idx: Int): String = if (idx in cols.indices) cols[idx].trim() else ""

            val title: String
            val username: String
            val password: String
            val url: String
            val notes: String
            val category: String
            val rawTotp: String

            if (hasHeader) {
                val rawTitle = col(idxTitle)
                url = col(idxUrl)
                username = col(idxUser)
                password = col(idxPass)
                notes = col(idxNote)
                category = col(idxCat).ifBlank { "Excel" }
                rawTotp = col(idxTotp)
                title = rawTitle.ifBlank { url.ifBlank { username.ifBlank { "Voce #$i" } } }
            } else {
                // Headerless table: skip single-cell title banners if row has only 1 column and >1 rows exist
                if (cols.count { it.isNotBlank() } == 1 && rows.size > 1) {
                    continue
                }
                when (cols.size) {
                    1 -> {
                        title = col(0)
                        username = ""
                        password = ""
                        url = ""
                        notes = ""
                    }
                    2 -> {
                        title = col(0)
                        username = ""
                        password = col(1)
                        url = ""
                        notes = ""
                    }
                    else -> {
                        title = col(0).ifBlank { "Voce #${i + 1}" }
                        username = col(1)
                        password = col(2)
                        val c3 = col(3)
                        if (c3.startsWith("http", ignoreCase = true) ||
                            (c3.contains(".") && !c3.contains(" "))
                        ) {
                            url = c3
                            notes = col(4)
                        } else {
                            url = ""
                            notes = listOf(c3, col(4)).filter { it.isNotBlank() }.joinToString(" · ")
                        }
                    }
                }
                category = "Excel"
                rawTotp = ""
            }

            if (title.isBlank() && username.isBlank() && password.isBlank() && notes.isBlank()) {
                continue
            }

            val totpSecret = if (rawTotp.startsWith("otpauth://", ignoreCase = true)) {
                TotpGenerator.parseOtpAuthUri(rawTotp)?.secret ?: ""
            } else {
                rawTotp
            }

            entries.add(
                VaultEntry(
                    type = EntryType.LOGIN.name,
                    title = title,
                    url = url,
                    username = username,
                    password = password,
                    notes = notes,
                    totpSecret = totpSecret,
                    category = category
                )
            )
        }
        return entries
    }

    private fun parseAllXlsxSheets(zipBytes: ByteArray): List<List<String>> {
        var sharedStringsXml: ByteArray? = null
        val sheets = sortedMapOf<String, ByteArray>()

        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name.trimStart('/')
                val lower = name.lowercase()
                if (lower.endsWith("sharedstrings.xml")) {
                    sharedStringsXml = zis.readBytes()
                } else if (lower.contains("worksheets/") && lower.endsWith(".xml") && !lower.contains("_rels")) {
                    sheets[lower] = zis.readBytes()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        if (sheets.isEmpty()) {
            error("Nessun foglio di lavoro trovato nel file .xlsx")
        }

        val sharedStrings = sharedStringsXml?.let { parseSharedStrings(it) } ?: emptyList()
        val allRows = mutableListOf<List<String>>()
        for ((_, sheetBytes) in sheets) {
            val sheetRows = parseWorksheetXml(sheetBytes, sharedStrings)
            if (sheetRows.isNotEmpty()) {
                allRows.addAll(sheetRows)
            }
        }
        return allRows
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val list = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var inSi = false
        var inPhonetic = false
        var inT = false
        val sb = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(':') ?: ""
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "si" -> {
                            inSi = true
                            sb.clear()
                        }
                        "rPh" -> inPhonetic = true
                        "t" -> if (inSi && !inPhonetic) inT = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inSi && !inPhonetic && inT) sb.append(parser.text ?: "")
                }
                XmlPullParser.END_TAG -> {
                    when (tag) {
                        "t" -> inT = false
                        "rPh" -> inPhonetic = false
                        "si" -> {
                            list.add(sb.toString())
                            inSi = false
                        }
                    }
                }
            }
            event = parser.next()
        }
        return list
    }

    private fun parseWorksheetXml(xmlBytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var currentRow = mutableListOf<String>()
        var inRow = false
        var inCell = false
        var inValue = false
        var inInlineText = false
        var cellType = ""
        var cellColIndex = 0
        val valueSb = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(':') ?: ""
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "row" -> {
                            inRow = true
                            currentRow = mutableListOf()
                        }
                        "c" -> if (inRow) {
                            inCell = true
                            cellType = parser.getAttributeValue(null, "t") ?: ""
                            val ref = parser.getAttributeValue(null, "r") ?: ""
                            cellColIndex = if (ref.isNotEmpty()) colIndexFromRef(ref) else currentRow.size
                            valueSb.clear()
                        }
                        "v" -> if (inCell) inValue = true
                        "t" -> if (inCell) inInlineText = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inCell && (inValue || inInlineText)) {
                        valueSb.append(parser.text ?: "")
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (tag) {
                        "v" -> inValue = false
                        "t" -> inInlineText = false
                        "c" -> if (inRow && inCell) {
                            val rawVal = valueSb.toString()
                            val resolved = when (cellType) {
                                "s" -> {
                                    val idx = rawVal.trim().toIntOrNull() ?: -1
                                    if (idx in sharedStrings.indices) sharedStrings[idx] else ""
                                }
                                "inlineStr", "str" -> rawVal
                                "b" -> if (rawVal.trim() == "1") "TRUE" else "FALSE"
                                else -> {
                                    if (rawVal.endsWith(".0") && rawVal.length > 2) {
                                        rawVal.dropLast(2)
                                    } else {
                                        rawVal
                                    }
                                }
                            }
                            if (cellColIndex in 0..200) {
                                while (currentRow.size < cellColIndex) {
                                    currentRow.add("")
                                }
                                if (cellColIndex == currentRow.size) {
                                    currentRow.add(resolved)
                                } else {
                                    currentRow[cellColIndex] = resolved
                                }
                            }
                            inCell = false
                        }
                        "row" -> if (inRow) {
                            rows.add(currentRow)
                            inRow = false
                        }
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun colIndexFromRef(ref: String): Int {
        var col = 0
        for (ch in ref) {
            if (ch in 'A'..'Z') {
                col = col * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                col = col * 26 + (ch - 'a' + 1)
            } else {
                break
            }
        }
        return (col - 1).coerceAtLeast(0)
    }

    private fun parseOdsRows(zipBytes: ByteArray): List<List<String>> {
        var contentXml: ByteArray? = null
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name.trimStart('/').equals("content.xml", ignoreCase = true)) {
                    contentXml = zis.readBytes()
                    break
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        val xmlBytes = contentXml ?: error("content.xml non trovato nel file .ods")
        val rows = mutableListOf<List<String>>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var currentRow = mutableListOf<String>()
        var inRow = false
        var inCell = false
        var inPara = false
        var repeatCols = 1
        val cellSb = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(':') ?: ""
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "table-row" -> {
                            inRow = true
                            currentRow = mutableListOf()
                        }
                        "table-cell" -> if (inRow) {
                            inCell = true
                            cellSb.clear()
                            repeatCols = 1
                            for (a in 0 until parser.attributeCount) {
                                if (parser.getAttributeName(a).endsWith("number-columns-repeated")) {
                                    repeatCols = parser.getAttributeValue(a).toIntOrNull()?.coerceIn(1, 30) ?: 1
                                }
                            }
                        }
                        "p" -> if (inCell) {
                            if (cellSb.isNotEmpty()) cellSb.append(" ")
                            inPara = true
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inCell && inPara) cellSb.append(parser.text ?: "")
                }
                XmlPullParser.END_TAG -> {
                    when (tag) {
                        "p" -> inPara = false
                        "table-cell" -> if (inRow && inCell) {
                            val valStr = cellSb.toString()
                            if (valStr.isNotEmpty() || currentRow.size < 20) {
                                repeat(repeatCols) {
                                    if (currentRow.size < 50) currentRow.add(valStr)
                                }
                            }
                            inCell = false
                        }
                        "table-row" -> if (inRow) {
                            rows.add(currentRow)
                            inRow = false
                        }
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun parseHtmlTableRows(html: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val trRegex = Regex("(?is)<tr[^>]*>(.*?)</tr>")
        val tdRegex = Regex("(?is)<t[dh][^>]*>(.*?)</t[dh]>")
        val tagStrip = Regex("<[^>]+>")

        for (trMatch in trRegex.findAll(html)) {
            val cells = mutableListOf<String>()
            for (tdMatch in tdRegex.findAll(trMatch.groupValues[1])) {
                val cleaned = tdMatch.groupValues[1]
                    .replace(tagStrip, " ")
                    .replace("&nbsp;", " ")
                    .replace("&amp;", "&")
                    .replace("&lt;", "<")
                    .replace("&gt;", ">")
                    .replace("&quot;", "\"")
                    .replace("&#39;", "'")
                    .replace(Regex("\s+"), " ")
                    .trim()
                cells.add(cleaned)
            }
            if (cells.isNotEmpty()) rows.add(cells)
        }
        return rows
    }

    private fun parseXml2003SpreadsheetRows(xml: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)), "UTF-8")

        var currentRow = mutableListOf<String>()
        var inRow = false
        var inData = false
        val sb = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(':') ?: ""
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "Row" -> {
                            inRow = true
                            currentRow = mutableListOf()
                        }
                        "Data" -> if (inRow) {
                            inData = true
                            sb.clear()
                        }
                    }
                }
                XmlPullParser.TEXT -> if (inData) sb.append(parser.text ?: "")
                XmlPullParser.END_TAG -> {
                    when (tag) {
                        "Data" -> if (inData) {
                            currentRow.add(sb.toString())
                            inData = false
                        }
                        "Row" -> if (inRow) {
                            rows.add(currentRow)
                            inRow = false
                        }
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    /**
     * Pure-Kotlin reader for legacy Excel 97-2003 (.xls OLE2 / BIFF8) files.
     */
    private fun parseLegacyXlsRows(oleBytes: ByteArray): List<List<String>> {
        val buf = ByteBuffer.wrap(oleBytes).order(ByteOrder.LITTLE_ENDIAN)
        if (oleBytes.size < 512) error("File .xls corrotto o troncato")

        val sectorShift = buf.getShort(30).toInt() and 0xFFFF
        val sectorSize = 1 shl sectorShift
        val firstDirSector = buf.getInt(48)

        val difat = mutableListOf<Int>()
        for (i in 0 until 109) {
            val sec = buf.getInt(76 + i * 4)
            if (sec >= 0) difat.add(sec)
        }

        fun sectorOffset(secId: Int): Int = (secId + 1) * sectorSize

        val fat = mutableListOf<Int>()
        for (fatSec in difat) {
            val off = sectorOffset(fatSec)
            if (off < 0 || off + sectorSize > oleBytes.size) continue
            for (j in 0 until sectorSize / 4) {
                fat.add(buf.getInt(off + j * 4))
            }
        }

        fun readChain(startSec: Int): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            var sec = startSec
            val visited = HashSet<Int>()
            while (sec >= 0 && sec < fat.size && visited.add(sec)) {
                val off = sectorOffset(sec)
                if (off < 0 || off + sectorSize > oleBytes.size) break
                out.write(oleBytes, off, sectorSize)
                sec = fat[sec]
            }
            return out.toByteArray()
        }

        val dirBytes = readChain(firstDirSector)
        var workbookStartSec = -1
        var workbookSize = 0
        var off = 0
        while (off + 128 <= dirBytes.size) {
            val dirBuf = ByteBuffer.wrap(dirBytes, off, 128).order(ByteOrder.LITTLE_ENDIAN)
            val nameLen = (dirBuf.getShort(64).toInt() and 0xFFFF)
            if (nameLen >= 2 && nameLen <= 64) {
                val nameChars = CharArray((nameLen / 2) - 1)
                for (c in nameChars.indices) {
                    nameChars[c] = dirBuf.getShort(c * 2).toInt().toChar()
                }
                val entryName = String(nameChars)
                if (entryName.equals("Workbook", ignoreCase = true) ||
                    entryName.equals("Book", ignoreCase = true)
                ) {
                    workbookStartSec = dirBuf.getInt(116)
                    workbookSize = dirBuf.getInt(120)
                    break
                }
            }
            off += 128
        }

        if (workbookStartSec < 0) {
            error("Impossibile leggere il flusso Workbook dal file .xls. Salvalo come .xlsx o .csv in Excel.")
        }

        val rawWb = readChain(workbookStartSec)
        val wbLen = if (workbookSize in 1..rawWb.size) workbookSize else rawWb.size
        val wb = ByteBuffer.wrap(rawWb, 0, wbLen).order(ByteOrder.LITTLE_ENDIAN)

        val sharedStrings = mutableListOf<String>()
        val cells = mutableMapOf<Int, MutableMap<Int, String>>()

        var pos = 0
        while (pos + 4 <= wbLen) {
            val recType = wb.getShort(pos).toInt() and 0xFFFF
            val recLen = wb.getShort(pos + 2).toInt() and 0xFFFF
            val dataStart = pos + 4
            if (dataStart + recLen > wbLen) break

            when (recType) {
                0x00FC -> { // SST
                    if (recLen >= 8) {
                        val uniqueCount = wb.getInt(dataStart + 4)
                        var p = dataStart + 8
                        val end = dataStart + recLen
                        for (sIdx in 0 until uniqueCount.coerceAtMost(50_000)) {
                            if (p + 3 > end) break
                            val cch = wb.getShort(p).toInt() and 0xFFFF
                            val flags = wb.get(p + 2).toInt() and 0xFF
                            p += 3
                            val isUnicode = (flags and 0x01) != 0
                            val hasAsian = (flags and 0x04) != 0
                            val hasRich = (flags and 0x08) != 0
                            var rtRuns = 0
                            var asianBytes = 0
                            if (hasRich && p + 2 <= end) {
                                rtRuns = wb.getShort(p).toInt() and 0xFFFF
                                p += 2
                            }
                            if (hasAsian && p + 4 <= end) {
                                asianBytes = wb.getInt(p)
                                p += 4
                            }
                            val byteCount = if (isUnicode) cch * 2 else cch
                            if (p + byteCount > end) break
                            val str = if (isUnicode) {
                                String(rawWb, p, byteCount, Charsets.UTF_16LE)
                            } else {
                                String(rawWb, p, byteCount, Charsets.ISO_8859_1)
                            }
                            sharedStrings.add(str)
                            p += byteCount + (rtRuns * 4) + asianBytes
                        }
                    }
                }
                0x00FD -> { // LABELSST
                    if (recLen >= 10) {
                        val r = wb.getShort(dataStart).toInt() and 0xFFFF
                        val c = wb.getShort(dataStart + 2).toInt() and 0xFFFF
                        val sstIdx = wb.getInt(dataStart + 6)
                        val text = if (sstIdx in sharedStrings.indices) sharedStrings[sstIdx] else ""
                        cells.getOrPut(r) { mutableMapOf() }[c] = text
                    }
                }
                0x0204 -> { // LABEL
                    if (recLen >= 8) {
                        val r = wb.getShort(dataStart).toInt() and 0xFFFF
                        val c = wb.getShort(dataStart + 2).toInt() and 0xFFFF
                        val len = wb.getShort(dataStart + 6).toInt() and 0xFFFF
                        if (dataStart + 8 + len <= dataStart + recLen) {
                            val text = String(rawWb, dataStart + 8, len, Charsets.ISO_8859_1)
                            cells.getOrPut(r) { mutableMapOf() }[c] = text
                        }
                    }
                }
                0x0203 -> { // NUMBER
                    if (recLen >= 14) {
                        val r = wb.getShort(dataStart).toInt() and 0xFFFF
                        val c = wb.getShort(dataStart + 2).toInt() and 0xFFFF
                        val num = wb.getDouble(dataStart + 6)
                        val str = if (num % 1.0 == 0.0) num.toLong().toString() else num.toString()
                        cells.getOrPut(r) { mutableMapOf() }[c] = str
                    }
                }
            }
            pos = dataStart + recLen
        }

        if (cells.isEmpty()) {
            error("Nessuna cella leggibile nel file .xls. Aprilo in Excel e salvalo come .xlsx o .csv.")
        }

        return cells.keys.sorted().map { rIdx ->
            val rowMap = cells[rIdx] ?: emptyMap()
            val maxCol = rowMap.keys.maxOrNull() ?: 0
            (0..maxCol).map { cIdx -> rowMap[cIdx] ?: "" }
        }
    }

    private fun parseCsvRows(text: String): List<List<String>> {
        val cleanText = text.removePrefix("\uFEFF")
        val firstLine = cleanText.lineSequence().firstOrNull { it.isNotBlank() } ?: return emptyList()

        val semicolons = firstLine.count { it == ';' }
        val commas = firstLine.count { it == ',' }
        val tabs = firstLine.count { it == '\t' }
        val pipes = firstLine.count { it == '|' }
        val delimiter = when {
            semicolons >= commas && semicolons >= tabs && semicolons >= pipes && semicolons > 0 -> ';'
            tabs > commas && tabs > semicolons && tabs >= pipes -> '\t'
            pipes > commas && pipes > semicolons -> '|'
            else -> ','
        }

        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0

        while (i < cleanText.length) {
            val c = cleanText[i]
            when {
                c == '"' -> {
                    if (inQuotes && i + 1 < cleanText.length && cleanText[i + 1] == '"') {
                        sb.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                c == delimiter && !inQuotes -> {
                    currentRow.add(sb.toString())
                    sb.clear()
                }
                (c == '\n' || c == '\r') && !inQuotes -> {
                    if (c == '\r' && i + 1 < cleanText.length && cleanText[i + 1] == '\n') {
                        i++
                    }
                    currentRow.add(sb.toString())
                    sb.clear()
                    rows.add(currentRow.toList())
                    currentRow.clear()
                }
                else -> sb.append(c)
            }
            i++
        }
        if (sb.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(sb.toString())
            rows.add(currentRow.toList())
        }
        return rows
    }
}

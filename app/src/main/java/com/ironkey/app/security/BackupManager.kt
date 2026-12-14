package com.ironkey.app.security

import android.content.Context
import android.net.Uri
import android.util.Xml
import com.ironkey.app.data.EntryType
import com.ironkey.app.data.VaultEntry
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/**
 * Portable .ironkey encrypted container format (v1) + native Excel (.xlsx) & CSV importer.
 */
object BackupManager {

    private const val FORMAT_VERSION = 1
    private const val EXPORT_PBKDF2_ITERATIONS = 310_000

    fun exportToUri(
        context: Context,
        uri: Uri,
        entries: List<VaultEntry>,
        masterPassword: CharArray
    ): Result<Int> = runCatching {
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

        val outBytes = container.toString(2).toByteArray(Charsets.UTF_8)

        val rawStream = runCatching {
            context.contentResolver.openOutputStream(uri, "w")
        }.getOrNull() ?: runCatching {
            context.contentResolver.openOutputStream(uri, "wt")
        }.getOrNull() ?: error("Impossibile aprire lo stream di destinazione su Drive/Memoria")

        BufferedOutputStream(rawStream).use { out ->
            out.write(outBytes)
            out.flush()
        }

        entries.size
    }

    fun importFromUri(
        context: Context,
        uri: Uri,
        backupPassword: CharArray
    ): Result<List<VaultEntry>> = runCatching {
        val raw = context.contentResolver.openInputStream(uri)?.use {
            it.readBytes().toString(Charsets.UTF_8)
        } ?: error("Impossibile leggere il file selezionato")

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

    /**
     * Imports passwords directly from Excel (.xlsx) or CSV (.csv) files.
     * Supports Italian and English headers, semicolon (;) or comma (,) CSV separators,
     * UTF-8 BOM, and even headerless spreadsheets (Service | Username | Password | Notes).
     */
    fun importSpreadsheetFromUri(context: Context, uri: Uri): Result<List<VaultEntry>> = runCatching {
        val bytes = context.contentResolver.openInputStream(uri)?.use {
            it.readBytes()
        } ?: error("Impossibile leggere il file selezionato")

        require(bytes.isNotEmpty()) { "Il file selezionato è vuoto" }

        // Detect legacy binary .xls (OLE2 compound file: D0 CF 11 E0)
        if (bytes.size >= 4 &&
            bytes[0] == 0xD0.toByte() &&
            bytes[1] == 0xCF.toByte() &&
            bytes[2] == 0x11.toByte() &&
            bytes[3] == 0xE0.toByte()
        ) {
            error("Formato Excel 97-2003 (.xls) non supportato: aprilo in Excel e salvalo come .xlsx o .csv")
        }

        // Detect .xlsx (ZIP archive starts with PK 0x50 0x4B)
        val isXlsx = bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()

        val rows: List<List<String>> = if (isXlsx) {
            parseXlsxRows(bytes)
        } else {
            parseCsvRows(bytes.toString(Charsets.UTF_8))
        }

        mapRowsToVaultEntries(rows)
    }

    private fun mapRowsToVaultEntries(rawRows: List<List<String>>): List<VaultEntry> {
        val rows = rawRows.filter { row -> row.any { it.isNotBlank() } }
        if (rows.isEmpty()) return emptyList()

        val firstRow = rows.first().map {
            it.removePrefix("\uFEFF").lowercase().trim()
        }

        val titleKeys = setOf(
            "name", "title", "titolo", "servizio", "service", "account",
            "piattaforma", "portale", "descrizione", "voce", "app", "sito/servizio"
        )
        val urlKeys = setOf(
            "url", "login_uri", "website", "sito", "sito web", "link",
            "indirizzo", "web", "dominio", "pagina"
        )
        val userKeys = setOf(
            "username", "login_username", "email", "e-mail", "mail", "utente",
            "nome utente", "user", "login", "id", "codice utente", "account utente"
        )
        val passKeys = setOf(
            "password", "login_password", "pass", "pwd", "psw", "chiave",
            "parola d'ordine", "segreto", "codice", "pin"
        )
        val noteKeys = setOf(
            "note", "notes", "annotazioni", "commenti", "dettagli", "altro", "info", "extra"
        )
        val catKeys = setOf(
            "category", "categoria", "cartella", "folder", "gruppo", "tipo"
        )
        val totpKeys = setOf("login_totp", "totp", "2fa", "otp")

        val idxTitle = firstRow.indexOfFirst { it in titleKeys }
        val idxUrl = firstRow.indexOfFirst { it in urlKeys }
        val idxUser = firstRow.indexOfFirst { it in userKeys }
        val idxPass = firstRow.indexOfFirst { it in passKeys }
        val idxNote = firstRow.indexOfFirst { it in noteKeys }
        val idxCat = firstRow.indexOfFirst { it in catKeys }
        val idxTotp = firstRow.indexOfFirst { it in totpKeys }

        val hasHeader = idxTitle >= 0 || idxUrl >= 0 || idxUser >= 0 || idxPass >= 0
        val startIndex = if (hasHeader) 1 else 0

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

    private fun parseXlsxRows(zipBytes: ByteArray): List<List<String>> {
        var sharedStringsXml: ByteArray? = null
        var firstSheetXml: ByteArray? = null
        var firstSheetName: String? = null

        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name
                if (name == "xl/sharedStrings.xml") {
                    sharedStringsXml = zis.readBytes()
                } else if (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml")) {
                    if (firstSheetName == null || name < firstSheetName!!) {
                        firstSheetName = name
                        firstSheetXml = zis.readBytes()
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val sheetBytes = firstSheetXml ?: error("Foglio di lavoro non trovato nel file .xlsx")
        val sharedStrings = sharedStringsXml?.let { parseSharedStrings(it) } ?: emptyList()
        return parseWorksheetXml(sheetBytes, sharedStrings)
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val list = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var inSi = false
        var inT = false
        val sb = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "si" -> {
                            inSi = true
                            sb.clear()
                        }
                        "t" -> if (inSi) inT = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inSi && inT) sb.append(parser.text ?: "")
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "t" -> inT = false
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
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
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
                        "t" -> if (inCell && cellType == "inlineStr") inInlineText = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inCell && (inValue || inInlineText)) {
                        valueSb.append(parser.text ?: "")
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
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
                                else -> {
                                    if (rawVal.endsWith(".0") && rawVal.length > 2) {
                                        rawVal.dropLast(2)
                                    } else {
                                        rawVal
                                    }
                                }
                            }
                            while (currentRow.size < cellColIndex) {
                                currentRow.add("")
                            }
                            if (cellColIndex == currentRow.size) {
                                currentRow.add(resolved)
                            } else {
                                currentRow[cellColIndex] = resolved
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

    private fun parseCsvRows(text: String): List<List<String>> {
        val cleanText = text.removePrefix("\uFEFF")
        val firstLine = cleanText.lineSequence().firstOrNull { it.isNotBlank() } ?: return emptyList()

        // Auto-detect delimiter (Italian Excel uses ';', international CSV uses ',')
        val semicolons = firstLine.count { it == ';' }
        val commas = firstLine.count { it == ',' }
        val tabs = firstLine.count { it == '\t' }
        val delimiter = when {
            semicolons > commas && semicolons >= tabs -> ';'
            tabs > commas && tabs > semicolons -> '\t'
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

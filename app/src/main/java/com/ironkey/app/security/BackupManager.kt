package com.ironkey.app.security

import android.content.Context
import android.net.Uri
import com.ironkey.app.data.EntryType
import com.ironkey.app.data.VaultEntry
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream

/**
 * Portable .ironkey encrypted container format (v1):
 * Uses PBKDF2-HMAC-SHA256 + AES-256-GCM.
 * Compatible natively with both Android and the offline HTML/WebCrypto PC Viewer.
 * Can be saved directly to Google Drive via Android Storage Access Framework (SAF)
 * with ZERO INTERNET permission in the app.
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

        // Google Drive DocumentsProvider supports "w" but throws/hangs on "wt" (truncate).
        // Try standard "w" first, with fallback to "wt" for providers that require truncation.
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

    fun importCsvFromUri(context: Context, uri: Uri): Result<List<VaultEntry>> = runCatching {
        val text = context.contentResolver.openInputStream(uri)?.use {
            it.bufferedReader().readText()
        } ?: error("Impossibile leggere il CSV")

        val lines = text.lines().filter { it.isNotBlank() }
        if (lines.size < 2) return@runCatching emptyList()

        val header = parseCsvLine(lines.first()).map { it.lowercase().trim() }
        val idxName = header.indexOfFirst { it in listOf("name", "title", "titolo") }
        val idxUrl = header.indexOfFirst { it in listOf("url", "login_uri", "website") }
        val idxUser = header.indexOfFirst { it in listOf("username", "login_username", "email") }
        val idxPass = header.indexOfFirst { it in listOf("password", "login_password") }
        val idxNote = header.indexOfFirst { it in listOf("note", "notes") }
        val idxTotp = header.indexOfFirst { it in listOf("login_totp", "totp") }

        val entries = mutableListOf<VaultEntry>()
        for (i in 1 until lines.size) {
            val cols = parseCsvLine(lines[i])
            fun col(idx: Int) = if (idx in cols.indices) cols[idx].trim() else ""
            val title = col(idxName).ifBlank { col(idxUrl).ifBlank { "Importato #$i" } }
            val rawTotp = col(idxTotp)
            val totpSecret = if (rawTotp.startsWith("otpauth://")) {
                TotpGenerator.parseOtpAuthUri(rawTotp)?.secret ?: ""
            } else rawTotp

            entries.add(
                VaultEntry(
                    type = EntryType.LOGIN.name,
                    title = title,
                    url = col(idxUrl),
                    username = col(idxUser),
                    password = col(idxPass),
                    notes = col(idxNote),
                    totpSecret = totpSecret,
                    category = "Importati"
                )
            )
        }
        entries
    }

    private fun parseCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        sb.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                c == ',' && !inQuotes -> {
                    result.add(sb.toString())
                    sb.clear()
                }
                else -> sb.append(c)
            }
            i++
        }
        result.add(sb.toString())
        return result
    }
}

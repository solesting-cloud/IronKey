package com.ironkey.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class CustomFieldItem(
    val id: String = java.util.UUID.randomUUID().toString(),
    val label: String,
    val value: String,
    val isSecret: Boolean = true
)

data class PasswordHistoryItem(
    val password: String,
    val timestamp: Long
)

data class ParsedNotesAndCustom(
    val plainNotes: String,
    val customFields: List<CustomFieldItem>
)

enum class ExpiryStatus {
    NONE,
    VALID,
    EXPIRING_SOON,
    EXPIRED
}

data class ExpiryCheckResult(
    val status: ExpiryStatus,
    val message: String
)

object ExtraFieldsCodec {
    private const val MARKER = "\n---IK_CUSTOM_JSON---\n"

    fun parseNotesAndCustomFields(rawNotes: String): ParsedNotesAndCustom {
        val idx = rawNotes.indexOf(MARKER)
        if (idx < 0) {
            return ParsedNotesAndCustom(plainNotes = rawNotes, customFields = emptyList())
        }
        val plain = rawNotes.substring(0, idx).trimEnd()
        val jsonStr = rawNotes.substring(idx + MARKER.length).trim()
        val list = mutableListOf<CustomFieldItem>()
        runCatching {
            val arr = JSONArray(jsonStr)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val lbl = o.optString("l", "").trim()
                val valStr = o.optString("v", "")
                val sec = o.optBoolean("s", true)
                if (lbl.isNotBlank() || valStr.isNotBlank()) {
                    list.add(
                        CustomFieldItem(
                            label = lbl.ifBlank { "Campo" },
                            value = valStr,
                            isSecret = sec
                        )
                    )
                }
            }
        }
        return ParsedNotesAndCustom(plainNotes = plain, customFields = list)
    }

    fun encodeNotesAndCustomFields(plainNotes: String, customFields: List<CustomFieldItem>): String {
        val cleanPlain = plainNotes.trim()
        val validFields = customFields.filter { it.label.isNotBlank() || it.value.isNotBlank() }
        if (validFields.isEmpty()) return cleanPlain

        val arr = JSONArray()
        for (f in validFields) {
            arr.put(
                JSONObject().apply {
                    put("l", f.label.trim().ifBlank { "Campo" })
                    put("v", f.value)
                    put("s", f.isSecret)
                }
            )
        }
        return cleanPlain + MARKER + arr.toString()
    }

    fun parsePasswordHistory(historyJson: String): List<PasswordHistoryItem> {
        if (historyJson.isBlank() || historyJson == "[]") return emptyList()
        val list = mutableListOf<PasswordHistoryItem>()
        runCatching {
            val arr = JSONArray(historyJson)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val pw = o.optString("p", o.optString("password", ""))
                val ts = o.optLong("t", o.optLong("timestamp", 0L))
                if (pw.isNotEmpty()) {
                    list.add(PasswordHistoryItem(password = pw, timestamp = ts))
                }
            }
        }
        return list.sortedByDescending { it.timestamp }
    }

    fun appendPasswordHistory(existingJson: String, oldPassword: String, newPassword: String): String {
        if (oldPassword.isBlank() || oldPassword == newPassword) return existingJson
        val current = parsePasswordHistory(existingJson).toMutableList()
        if (current.firstOrNull()?.password != oldPassword) {
            current.add(0, PasswordHistoryItem(password = oldPassword, timestamp = System.currentTimeMillis()))
        }
        val trimmed = current.take(10)
        val arr = JSONArray()
        for (item in trimmed) {
            arr.put(
                JSONObject().apply {
                    put("p", item.password)
                    put("t", item.timestamp)
                }
            )
        }
        return arr.toString()
    }

    fun formatTimestamp(ts: Long): String {
        if (ts <= 0L) return "Data non disponibile"
        return SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ITALY).format(Date(ts))
    }

    fun checkCardExpiry(rawExpiry: String, nowMs: Long = System.currentTimeMillis()): ExpiryCheckResult {
        val clean = rawExpiry.trim()
        if (clean.isEmpty()) return ExpiryCheckResult(ExpiryStatus.NONE, "")
        val parts = clean.split("/", "-", ".", " ").filter { it.isNotBlank() }
        if (parts.size < 2) return ExpiryCheckResult(ExpiryStatus.NONE, "")

        val month = parts[0].toIntOrNull() ?: return ExpiryCheckResult(ExpiryStatus.NONE, "")
        var year = parts[1].toIntOrNull() ?: return ExpiryCheckResult(ExpiryStatus.NONE, "")
        if (month !in 1..12) return ExpiryCheckResult(ExpiryStatus.NONE, "")
        if (year < 100) year += 2000

        val expCal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
        }
        val diffDays = (expCal.timeInMillis - nowMs) / (1000L * 60L * 60L * 24L)
        return when {
            diffDays < 0 -> ExpiryCheckResult(ExpiryStatus.EXPIRED, "Carta scaduta ($clean)")
            diffDays <= 60 -> ExpiryCheckResult(ExpiryStatus.EXPIRING_SOON, "In scadenza tra ${diffDays}g ($clean)")
            else -> ExpiryCheckResult(ExpiryStatus.VALID, "Valida fino a $clean")
        }
    }
}

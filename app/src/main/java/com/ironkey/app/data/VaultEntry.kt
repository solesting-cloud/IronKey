package com.ironkey.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

enum class EntryType(val label: String) {
    LOGIN("Login"),
    CARD("Carta"),
    NOTE("Nota Sicura"),
    IDENTITY("Documento")
}

@Entity(tableName = "vault_entries")
data class VaultEntry(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val type: String = EntryType.LOGIN.name,
    val title: String,
    val username: String = "",
    val password: String = "",
    val url: String = "",
    val totpSecret: String = "",
    val totpIssuer: String = "",
    val cardHolder: String = "",
    val cardNumber: String = "",
    val cardExpiry: String = "",
    val cardCvv: String = "",
    val cardPin: String = "",
    val documentNumber: String = "",
    val notes: String = "",
    val category: String = "Generale",
    val isFavorite: Boolean = false,
    val passwordHistoryJson: String = "[]",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null
) {
    fun entryType(): EntryType = runCatching { EntryType.valueOf(type) }.getOrDefault(EntryType.LOGIN)
}

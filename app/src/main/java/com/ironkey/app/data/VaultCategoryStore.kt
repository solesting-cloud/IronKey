package com.ironkey.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.categoryDataStore: DataStore<Preferences> by preferencesDataStore(name = "ironkey_categories")

class VaultCategoryStore(private val context: Context) {

    companion object {
        val DEFAULT_FOLDERS = listOf(
            "Generale",
            "Banche & Carte",
            "Email & Account",
            "Lavoro",
            "Social",
            "Shopping",
            "2FA",
            "Excel"
        )
        private val CUSTOM_FOLDERS_KEY = stringSetPreferencesKey("custom_folders_set")
    }

    val customFoldersFlow: Flow<Set<String>> = context.categoryDataStore.data.map { prefs ->
        prefs[CUSTOM_FOLDERS_KEY]?.map { it.trim() }?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
    }

    suspend fun createFolder(rawName: String): String? {
        val cleaned = rawName.trim().replace(Regex("\\s+"), " ")
        if (cleaned.isBlank()) return null
        context.categoryDataStore.edit { prefs ->
            val current = prefs[CUSTOM_FOLDERS_KEY]?.toMutableSet() ?: mutableSetOf()
            val existingCase = current.firstOrNull { it.equals(cleaned, ignoreCase = true) }
            if (existingCase == null && DEFAULT_FOLDERS.none { it.equals(cleaned, ignoreCase = true) }) {
                current.add(cleaned)
                prefs[CUSTOM_FOLDERS_KEY] = current
            }
        }
        return cleaned
    }
}

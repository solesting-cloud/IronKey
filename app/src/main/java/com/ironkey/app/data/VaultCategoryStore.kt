package com.ironkey.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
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
        private val DELETED_FOLDERS_KEY = stringSetPreferencesKey("deleted_folders_set")
        private val ACTIVE_FOLDER_KEY = stringPreferencesKey("active_folder_filter")
    }

    val customFoldersFlow: Flow<Set<String>> = context.categoryDataStore.data.map { prefs ->
        prefs[CUSTOM_FOLDERS_KEY]?.map { it.trim() }?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
    }

    val deletedFoldersFlow: Flow<Set<String>> = context.categoryDataStore.data.map { prefs ->
        prefs[DELETED_FOLDERS_KEY]?.map { it.trim() }?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
    }

    val activeFolderFlow: Flow<String> = context.categoryDataStore.data.map { prefs ->
        prefs[ACTIVE_FOLDER_KEY]?.trim()?.ifBlank { "Tutte" } ?: "Tutte"
    }

    suspend fun setActiveFolder(folderName: String) {
        val cleaned = folderName.trim().ifBlank { "Tutte" }
        context.categoryDataStore.edit { prefs ->
            prefs[ACTIVE_FOLDER_KEY] = cleaned
        }
    }

    suspend fun createFolder(rawName: String): String? {
        val cleaned = rawName.trim().replace(Regex("\\s+"), " ")
        if (cleaned.isBlank()) return null
        context.categoryDataStore.edit { prefs ->
            val deleted = prefs[DELETED_FOLDERS_KEY]?.toMutableSet() ?: mutableSetOf()
            deleted.removeAll { it.equals(cleaned, ignoreCase = true) }
            prefs[DELETED_FOLDERS_KEY] = deleted

            val current = prefs[CUSTOM_FOLDERS_KEY]?.toMutableSet() ?: mutableSetOf()
            val existingCase = current.firstOrNull { it.equals(cleaned, ignoreCase = true) }
            if (existingCase == null && DEFAULT_FOLDERS.none { it.equals(cleaned, ignoreCase = true) }) {
                current.add(cleaned)
                prefs[CUSTOM_FOLDERS_KEY] = current
            }
            prefs[ACTIVE_FOLDER_KEY] = cleaned
        }
        return cleaned
    }

    suspend fun renameFolder(oldName: String, rawNewName: String): String? {
        val oldTrim = oldName.trim()
        val newCleaned = rawNewName.trim().replace(Regex("\\s+"), " ")
        if (oldTrim.isBlank() || newCleaned.isBlank()) return null

        context.categoryDataStore.edit { prefs ->
            val current = prefs[CUSTOM_FOLDERS_KEY]?.toMutableSet() ?: mutableSetOf()
            current.removeAll { it.equals(oldTrim, ignoreCase = true) }

            val deleted = prefs[DELETED_FOLDERS_KEY]?.toMutableSet() ?: mutableSetOf()
            deleted.removeAll { it.equals(newCleaned, ignoreCase = true) }
            if (DEFAULT_FOLDERS.any { it.equals(oldTrim, ignoreCase = true) } &&
                !oldTrim.equals(newCleaned, ignoreCase = true)
            ) {
                deleted.add(oldTrim)
            }

            if (DEFAULT_FOLDERS.none { it.equals(newCleaned, ignoreCase = true) } &&
                current.none { it.equals(newCleaned, ignoreCase = true) }
            ) {
                current.add(newCleaned)
            }

            prefs[CUSTOM_FOLDERS_KEY] = current
            prefs[DELETED_FOLDERS_KEY] = deleted
            prefs[ACTIVE_FOLDER_KEY] = newCleaned
        }
        return newCleaned
    }

    suspend fun deleteFolder(folderName: String) {
        val target = folderName.trim()
        if (target.isBlank()) return
        context.categoryDataStore.edit { prefs ->
            val current = prefs[CUSTOM_FOLDERS_KEY]?.toMutableSet() ?: mutableSetOf()
            current.removeAll { it.equals(target, ignoreCase = true) }
            prefs[CUSTOM_FOLDERS_KEY] = current

            val deleted = prefs[DELETED_FOLDERS_KEY]?.toMutableSet() ?: mutableSetOf()
            deleted.add(target)
            prefs[DELETED_FOLDERS_KEY] = deleted
            prefs[ACTIVE_FOLDER_KEY] = "Tutte"
        }
    }
}

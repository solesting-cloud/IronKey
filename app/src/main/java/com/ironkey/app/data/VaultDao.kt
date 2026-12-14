package com.ironkey.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface VaultDao {

    @Query("SELECT * FROM vault_entries WHERE deletedAt IS NULL ORDER BY isFavorite DESC, title COLLATE NOCASE ASC")
    fun observeActiveEntries(): Flow<List<VaultEntry>>

    @Query("SELECT * FROM vault_entries WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun observeTrashEntries(): Flow<List<VaultEntry>>

    @Query("SELECT * FROM vault_entries WHERE deletedAt IS NULL AND totpSecret != '' ORDER BY title COLLATE NOCASE ASC")
    fun observeTotpEntries(): Flow<List<VaultEntry>>

    @Query("SELECT * FROM vault_entries WHERE deletedAt IS NULL")
    suspend fun getAllActiveEntries(): List<VaultEntry>

    @Query("SELECT * FROM vault_entries WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): VaultEntry?

    @Query("SELECT * FROM vault_entries WHERE deletedAt IS NULL AND type = 'LOGIN' AND (LOWER(url) LIKE '%' || LOWER(:query) || '%' OR LOWER(title) LIKE '%' || LOWER(:query) || '%')")
    suspend fun findLoginsForDomain(query: String): List<VaultEntry>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: VaultEntry)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<VaultEntry>)

    @Update
    suspend fun update(entry: VaultEntry)

    @Query("UPDATE vault_entries SET deletedAt = :timestamp WHERE id = :id")
    suspend fun moveToTrash(id: String, timestamp: Long = System.currentTimeMillis())

    @Query("UPDATE vault_entries SET deletedAt = NULL WHERE id = :id")
    suspend fun restoreFromTrash(id: String)

    @Query("DELETE FROM vault_entries WHERE id = :id")
    suspend fun deletePermanently(id: String)

    @Query("DELETE FROM vault_entries WHERE deletedAt IS NOT NULL")
    suspend fun emptyTrash()
}

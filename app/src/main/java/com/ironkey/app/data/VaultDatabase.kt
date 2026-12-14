package com.ironkey.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.ironkey.app.security.CryptoEngine
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(entities = [VaultEntry::class], version = 1, exportSchema = false)
abstract class VaultDatabase : RoomDatabase() {
    abstract fun vaultDao(): VaultDao

    companion object {
        const val DB_NAME = "ironkey_vault.db"

        fun open(context: Context, dekBytes: ByteArray): VaultDatabase {
            val hexPassphrase = CryptoEngine.bytesToHex(dekBytes)
            val passBytes = hexPassphrase.concatToString().toByteArray(Charsets.UTF_8)
            CryptoEngine.wipe(hexPassphrase)
            val factory = SupportOpenHelperFactory(passBytes)
            return Room.databaseBuilder(
                context.applicationContext,
                VaultDatabase::class.java,
                DB_NAME
            )
                .openHelperFactory(factory)
                .build()
        }
    }
}

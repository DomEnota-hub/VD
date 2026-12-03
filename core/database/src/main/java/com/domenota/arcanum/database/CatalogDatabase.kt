package com.domenota.arcanum.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [MediaEntity::class, CategoryEntity::class, TagEntity::class, MediaTagEntity::class,
    ImportBatchEntity::class, ImportItemEntity::class],
    version = 2, exportSchema = true)
abstract class CatalogDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao
    abstract fun organizationDao(): OrganizationDao
    abstract fun importDao(): ImportDao

    companion object {
        fun open(context: Context): CatalogDatabase =
            Room.databaseBuilder(context.applicationContext, CatalogDatabase::class.java, "arcanum-catalog.db")
                .addMigrations(MIGRATION_1_2)
                // One connection makes synchronous policy apply to every reader/writer.
                // EXTRA also syncs rollback-journal directory changes on supported storage.
                // Durability is preferred over concurrent reads during short writes.
                .setJournalMode(JournalMode.TRUNCATE)
                .addCallback(object : Callback() {
                    override fun onOpen(db: SupportSQLiteDatabase) {
                        db.execSQL("PRAGMA synchronous = EXTRA")
                        val sync = db.query("PRAGMA synchronous").use {
                            check(it.moveToFirst()) { "Missing SQLite synchronous setting" }
                            it.getInt(0)
                        }
                        val journal = db.query("PRAGMA journal_mode").use {
                            check(it.moveToFirst()) { "Missing SQLite journal mode" }
                            it.getString(0).lowercase(java.util.Locale.ROOT)
                        }
                        check(sync == 3 && !db.isWriteAheadLoggingEnabled &&
                            journal in setOf("delete", "truncate", "persist")) {
                            "Durable catalog configuration unavailable: synchronous=$sync, journal=$journal, wal=${db.isWriteAheadLoggingEnabled}"
                        }
                    }
                })
                .build() // Never add fallbackToDestructiveMigration: user data must survive upgrades.
    }
}

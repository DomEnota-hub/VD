package com.domenota.arcanum.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Preserve all existing memberships, season/episode numbers, progress and IDs. */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE collections ADD COLUMN cycleLayout TEXT NOT NULL DEFAULT 'SEASONS'")
    }
}

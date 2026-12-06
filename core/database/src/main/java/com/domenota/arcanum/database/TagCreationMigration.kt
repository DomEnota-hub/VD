package com.domenota.arcanum.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Historical tag dates were not recorded. Leave them NULL rather than inventing dates. */
val MIGRATION_8_9=object:Migration(8,9){
    override fun migrate(db:SupportSQLiteDatabase){
        db.execSQL("ALTER TABLE tags ADD COLUMN createdAt INTEGER")
    }
}

package com.domenota.arcanum.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Only nullable batch metadata; existing queue/media IDs and all links are preserved. */
val MIGRATION_7_8=object:Migration(7,8){
    override fun migrate(db:SupportSQLiteDatabase){
        db.execSQL("ALTER TABLE import_batches ADD COLUMN assignmentTagIds TEXT")
        db.execSQL("ALTER TABLE import_batches ADD COLUMN assignmentPersonIds TEXT")
        db.execSQL("ALTER TABLE import_batches ADD COLUMN assignmentCollectionId TEXT")
    }
}

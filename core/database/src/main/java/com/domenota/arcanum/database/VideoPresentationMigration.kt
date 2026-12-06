package com.domenota.arcanum.database
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Only private presentation metadata; no original/media relationship is rewritten. */
val MIGRATION_6_7=object:Migration(6,7){
    override fun migrate(db:SupportSQLiteDatabase){
        db.execSQL("ALTER TABLE media ADD COLUMN coverTimeMs INTEGER")
        db.execSQL("ALTER TABLE media ADD COLUMN coverRevision INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE media ADD COLUMN previewPlan TEXT")
        repairCatalogSearchTriggers(db)
    }
}

package com.domenota.arcanum.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Add an inert journal; no existing catalog or queue state is rewritten. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS `source_removal_attempts` (
            `id` TEXT NOT NULL, `itemId` TEXT NOT NULL, `sourceUri` TEXT NOT NULL,
            `sourceIdentity` TEXT NOT NULL, `route` TEXT NOT NULL, `storageName` TEXT NOT NULL,
            `verifiedSize` INTEGER NOT NULL, `verifiedSha256` TEXT NOT NULL,
            `createdAt` INTEGER NOT NULL, `state` TEXT NOT NULL, `outcome` TEXT,
            `finishedAt` INTEGER, PRIMARY KEY(`id`),
            FOREIGN KEY(`itemId`) REFERENCES `import_items`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT)""")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_source_removal_attempts_itemId` ON `source_removal_attempts` (`itemId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_source_removal_attempts_state` ON `source_removal_attempts` (`state`)")
    }
}

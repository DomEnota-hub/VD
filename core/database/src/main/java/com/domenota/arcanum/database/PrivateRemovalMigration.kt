package com.domenota.arcanum.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Keep all export history while making the mediaId a historical identifier.
 * A separate intent survives interrupted removal of an owned file. */
val MIGRATION_4_5=object: Migration(4,5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE import_batches ADD COLUMN seriesId TEXT")
        db.execSQL("ALTER TABLE import_batches ADD COLUMN season INTEGER")
        db.execSQL("ALTER TABLE import_batches ADD COLUMN firstEpisode INTEGER")
        db.execSQL("ALTER TABLE import_items ADD COLUMN seriesIssue TEXT")
        db.execSQL("ALTER TABLE export_batches ADD COLUMN conflictPolicy TEXT NOT NULL DEFAULT 'KEEP_BOTH'")
        db.execSQL("""CREATE TABLE `export_items_new` (`id` TEXT NOT NULL, `batchId` TEXT NOT NULL,
            `mediaId` TEXT NOT NULL, `ordinal` INTEGER NOT NULL, `name` TEXT NOT NULL,
            `state` TEXT NOT NULL, `destinationUri` TEXT, `verifiedSize` INTEGER,
            `verifiedSha256` TEXT, `copiedBytes` INTEGER NOT NULL, `errorCode` TEXT, `backupUri` TEXT,
            PRIMARY KEY(`id`), FOREIGN KEY(`batchId`) REFERENCES `export_batches`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)""")
        db.execSQL("""INSERT INTO export_items_new (id,batchId,mediaId,ordinal,name,state,destinationUri,verifiedSize,verifiedSha256,copiedBytes,errorCode)
            SELECT id,batchId,mediaId,ordinal,name,state,destinationUri,verifiedSize,verifiedSha256,copiedBytes,errorCode FROM export_items""")
        db.execSQL("DROP TABLE export_items")
        db.execSQL("ALTER TABLE export_items_new RENAME TO export_items")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_export_items_mediaId ON export_items(mediaId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_export_items_state ON export_items(state)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_export_items_batchId_ordinal ON export_items(batchId,ordinal)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_export_items_batchId_mediaId ON export_items(batchId,mediaId)")
        db.execSQL("""CREATE TABLE IF NOT EXISTS `private_removals` (`mediaId` TEXT NOT NULL, `storageName` TEXT NOT NULL,
            `sizeBytes` INTEGER NOT NULL,`sha256` TEXT NOT NULL,`trashStamp` INTEGER NOT NULL,`purpose` TEXT NOT NULL,
            `exportItemId` TEXT,`createdAt` INTEGER NOT NULL,`state` TEXT NOT NULL, PRIMARY KEY(`mediaId`))""")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_private_removals_state ON private_removals(state)")
        db.execSQL("""CREATE TABLE IF NOT EXISTS metadata_jobs (mediaId TEXT NOT NULL, state TEXT NOT NULL, updatedAt INTEGER NOT NULL,
            PRIMARY KEY(mediaId), FOREIGN KEY(mediaId) REFERENCES media(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_metadata_jobs_state ON metadata_jobs(state)")
    }
}

package com.domenota.arcanum.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Add the durable import queue; preserve the entire v1 catalog and links. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS `import_batches` (
            `id` TEXT NOT NULL, `mode` TEXT NOT NULL, `createdAt` INTEGER NOT NULL,
            `runState` TEXT NOT NULL, PRIMARY KEY(`id`))""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS `import_items` (
            `id` TEXT NOT NULL, `batchId` TEXT NOT NULL, `ordinal` INTEGER NOT NULL,
            `sourceUri` TEXT NOT NULL, `originalName` TEXT NOT NULL, `mimeType` TEXT NOT NULL,
            `kind` TEXT NOT NULL, `expectedSize` INTEGER, `state` TEXT NOT NULL,
            `verifiedSize` INTEGER, `verifiedSha256` TEXT, `errorCode` TEXT,
            PRIMARY KEY(`id`), FOREIGN KEY(`batchId`) REFERENCES `import_batches`(`id`)
            ON UPDATE NO ACTION ON DELETE CASCADE)""")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_import_items_batchId_ordinal` ON `import_items` (`batchId`, `ordinal`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_import_items_state` ON `import_items` (`state`)")
    }
}

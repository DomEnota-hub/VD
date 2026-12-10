package com.domenota.arcanum.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class SourceRemovalMigrationTest {
    @Test fun upgradeActualV2SchemaKeepsCatalogLinksAndRetainedMove() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "source-removal-migration.db"
        context.deleteDatabase(name)
        try {
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
                // SQL taken from the compiler-exported schema 2.json, not current Room.
                old.execSQL("""CREATE TABLE IF NOT EXISTS `media` (`id` TEXT NOT NULL, `kind` TEXT NOT NULL, `storageName` TEXT NOT NULL, `title` TEXT NOT NULL, `originalName` TEXT NOT NULL, `mimeType` TEXT NOT NULL, `sizeBytes` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, `categoryId` TEXT, `description` TEXT NOT NULL, `sha256` TEXT, `createdAt` INTEGER, `durationMs` INTEGER, `width` INTEGER, `height` INTEGER, `pageCount` INTEGER, `favorite` INTEGER NOT NULL, `trashedAt` INTEGER, `positionMs` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )""")
                old.execSQL("""CREATE INDEX IF NOT EXISTS `index_media_categoryId` ON `media` (`categoryId`)""")
                old.execSQL("""CREATE INDEX IF NOT EXISTS `index_media_trashedAt_addedAt_id` ON `media` (`trashedAt`, `addedAt`, `id`)""")
                old.execSQL("""CREATE INDEX IF NOT EXISTS `index_media_sha256` ON `media` (`sha256`)""")
                old.execSQL("""CREATE TABLE IF NOT EXISTS `categories` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, PRIMARY KEY(`id`))""")
                old.execSQL("""CREATE TABLE IF NOT EXISTS `tags` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `normalizedName` TEXT NOT NULL, PRIMARY KEY(`id`))""")
                old.execSQL("""CREATE UNIQUE INDEX IF NOT EXISTS `index_tags_normalizedName` ON `tags` (`normalizedName`)""")
                old.execSQL("""CREATE TABLE IF NOT EXISTS `media_tags` (`mediaId` TEXT NOT NULL, `tagId` TEXT NOT NULL, PRIMARY KEY(`mediaId`, `tagId`), FOREIGN KEY(`mediaId`) REFERENCES `media`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`tagId`) REFERENCES `tags`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )""")
                old.execSQL("""CREATE INDEX IF NOT EXISTS `index_media_tags_tagId` ON `media_tags` (`tagId`)""")
                old.execSQL("""CREATE TABLE IF NOT EXISTS `import_batches` (`id` TEXT NOT NULL, `mode` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `runState` TEXT NOT NULL, PRIMARY KEY(`id`))""")
                old.execSQL("""CREATE TABLE IF NOT EXISTS `import_items` (`id` TEXT NOT NULL, `batchId` TEXT NOT NULL, `ordinal` INTEGER NOT NULL, `sourceUri` TEXT NOT NULL, `originalName` TEXT NOT NULL, `mimeType` TEXT NOT NULL, `kind` TEXT NOT NULL, `expectedSize` INTEGER, `state` TEXT NOT NULL, `verifiedSize` INTEGER, `verifiedSha256` TEXT, `errorCode` TEXT, PRIMARY KEY(`id`), FOREIGN KEY(`batchId`) REFERENCES `import_batches`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )""")
                old.execSQL("""CREATE UNIQUE INDEX IF NOT EXISTS `index_import_items_batchId_ordinal` ON `import_items` (`batchId`, `ordinal`)""")
                old.execSQL("""CREATE INDEX IF NOT EXISTS `index_import_items_state` ON `import_items` (`state`)""")
                old.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
                old.execSQL("INSERT OR REPLACE INTO room_master_table VALUES (42, '77c6a49e1e8ca7ce6cd30b27738c1f5e')")
                old.execSQL("INSERT INTO categories VALUES ('c', 'Архив')")
                old.execSQL("INSERT INTO tags VALUES ('t', 'Тег', 'тег')")
                val sha = "a".repeat(64)
                old.execSQL("""INSERT INTO media (id,kind,storageName,title,originalName,mimeType,sizeBytes,addedAt,
                    categoryId,description,sha256,favorite,positionMs)
                    VALUES ('i','VIDEO','i.bin','Видео','i.mp4','video/mp4',5000000000,1,'c','',?,1,42)""",
                    arrayOf(sha))
                old.execSQL("INSERT INTO media_tags VALUES ('i','t')")
                old.execSQL("INSERT INTO import_batches VALUES ('b','MOVE',1,'READY')")
                old.execSQL("""INSERT INTO import_items VALUES ('i','b',0,'content://media/external/video/media/123',
                    'i.mp4','video/mp4','VIDEO',5000000000,'SOURCE_RETAINED',5000000000,?,'SOURCE_DELETE_NOT_ENABLED')""",
                    arrayOf(sha))
                old.version = 2
            }
            val migrated = Room.databaseBuilder(context, CatalogDatabase::class.java, name)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16).build()
            try {
                val row = migrated.mediaDao().find("i")!!
                assertEquals(5_000_000_000L, row.sizeBytes)
                assertEquals("c", row.categoryId)
                assertTrue(row.favorite)
                assertEquals(42L, row.positionMs)
                assertEquals(listOf("t"), migrated.organizationDao().tagIds("i"))
                assertEquals("SOURCE_RETAINED", migrated.importDao().item("i")!!.state)
                assertNull(migrated.sourceRemovalDao().forItem("i"))
                val proof = SourceRemovalProof("content://media/external/video/media/123",
                    "external/video/123", SourceRemovalRoute.MEDIASTORE, row.sizeBytes, row.sha256!!,
                    row.storageName, row.sizeBytes, row.sha256!!)
                migrated.sourceRemovalDao().recordIntent("a", "i", proof, 3)
            } finally { migrated.close() }
            val reopened = Room.databaseBuilder(context, CatalogDatabase::class.java, name)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16).build()
            try {
                assertEquals("REQUESTED", reopened.sourceRemovalDao().forItem("i")!!.state)
                assertEquals(1, reopened.sourceRemovalDao().recoverInterrupted(4))
                assertEquals("UNKNOWN", reopened.sourceRemovalDao().forItem("i")!!.state)
                assertEquals("SOURCE_RETAINED", reopened.importDao().item("i")!!.state)
            } finally { reopened.close() }
        } finally { context.deleteDatabase(name) }
    }
}

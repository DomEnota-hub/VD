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
class CatalogFeatureMigrationTest {
    @Test fun upgradeActualPreview3SchemaPreservesCatalogAndRemovalJournal() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "catalog-feature-migration.db"
        context.deleteDatabase(name)
        try {
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
                // Exact table/index/identity SQL from the committed Room compiler export 3.json.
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
                old.execSQL("""CREATE TABLE IF NOT EXISTS `source_removal_attempts` (`id` TEXT NOT NULL, `itemId` TEXT NOT NULL, `sourceUri` TEXT NOT NULL, `sourceIdentity` TEXT NOT NULL, `route` TEXT NOT NULL, `storageName` TEXT NOT NULL, `verifiedSize` INTEGER NOT NULL, `verifiedSha256` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `state` TEXT NOT NULL, `outcome` TEXT, `finishedAt` INTEGER, PRIMARY KEY(`id`), FOREIGN KEY(`itemId`) REFERENCES `import_items`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )""")
                old.execSQL("""CREATE UNIQUE INDEX IF NOT EXISTS `index_source_removal_attempts_itemId` ON `source_removal_attempts` (`itemId`)""")
                old.execSQL("""CREATE INDEX IF NOT EXISTS `index_source_removal_attempts_state` ON `source_removal_attempts` (`state`)""")
                old.execSQL("""CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)""")
                old.execSQL("""INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '3ac05783383587440f0c0cb3683f6de1')""")
                old.execSQL("INSERT INTO categories VALUES ('c','Архив')")
                old.execSQL("INSERT INTO tags VALUES ('t','Природа','природа')")
                val hash = "a".repeat(64)
                old.execSQL("""INSERT INTO media (id,kind,storageName,title,originalName,mimeType,sizeBytes,addedAt,
                    categoryId,description,sha256,favorite,positionMs) VALUES
                    ('m','VIDEO','m.bin','Видео','m.mp4','video/mp4',5000000000,1,'c','Старое описание',?,1,42)""",
                    arrayOf(hash))
                old.execSQL("INSERT INTO media_tags VALUES ('m','t')")
                old.execSQL("INSERT INTO import_batches VALUES ('b','MOVE',1,'READY')")
                old.execSQL("""INSERT INTO import_items VALUES ('m','b',0,'content://media/external/video/media/123',
                    'm.mp4','video/mp4','VIDEO',5000000000,'SOURCE_RETAINED',5000000000,?,'SOURCE_DELETE_NOT_ENABLED')""",
                    arrayOf(hash))
                old.execSQL("""INSERT INTO source_removal_attempts VALUES ('a','m','content://media/external/video/media/123',
                    'external/video/123','MEDIASTORE','m.bin',5000000000,?,3,'UNKNOWN',NULL,NULL)""", arrayOf(hash))
                old.version = 3
            }
            val migrated = Room.databaseBuilder(context, CatalogDatabase::class.java, name)
                .addMigrations(MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16).allowMainThreadQueries().build()
            try {
                // Opening via Room invokes the real migration and validates against its current generated schema.
                val row = requireNotNull(migrated.mediaDao().find("m"))
                assertEquals(5_000_000_000L, row.sizeBytes)
                assertEquals("m.bin", row.storageName)
                assertEquals("a".repeat(64), row.sha256)
                assertEquals("c", row.categoryId)
                assertTrue(row.favorite)
                assertEquals(42L, row.positionMs)
                assertEquals("Старое описание", row.description)
                assertEquals(listOf("t"), migrated.organizationDao().tagIds("m"))
                assertEquals("SOURCE_RETAINED", migrated.importDao().item("m")!!.state)
                assertEquals("UNKNOWN", migrated.sourceRemovalDao().forItem("m")!!.state)
                assertNull(migrated.relationsDao().tag("t")!!.createdAt)
                val sql = migrated.openHelper.writableDatabase
                sql.query("SELECT normalizedName FROM categories WHERE id='c'").use {
                    assertTrue(it.moveToFirst()); assertEquals(catalogKey("Архив"), it.getString(0))
                }
                sql.query("SELECT body FROM media_search WHERE mediaId='m'").use {
                    assertTrue("Migrated row must be present in FTS", it.moveToFirst())
                    assertTrue(it.getString(0).contains("Архив"))
                    assertTrue(it.getString(0).contains("Природа"))
                }
                assertEquals(1, migrated.mediaDao().libraryCount(LibraryQuery(text = "архив").build(true)))
                assertEquals(1, migrated.mediaDao().libraryCount(LibraryQuery(text = "природа").build(true)))
                assertEquals(1, migrated.mediaDao().libraryCount(LibraryQuery(text = "архив природа").build(true)))
                assertEquals(1, migrated.mediaDao().libraryCount(LibraryQuery(text = "архи прир").build(true)))
                assertEquals(0, migrated.mediaDao().libraryCount(LibraryQuery(text = "архив отсутствует").build(true)))
                sql.execSQL("INSERT INTO tag_aliases VALUES ('t','пейзаж','Пейзаж')")
                assertEquals(1, migrated.mediaDao().libraryCount(LibraryQuery(text = "пейзаж").build(true)))
                sql.execSQL("DELETE FROM tag_aliases WHERE tagId='t'")
                assertEquals(0, migrated.mediaDao().libraryCount(LibraryQuery(text = "пейзаж").build(true)))
                // A new annotation must be indexed by the installed migration triggers.
                sql.execSQL("""INSERT INTO video_markers
                    (id,mediaId,name,startMs,endMs,description,favorite,searchText,createdAt)
                    VALUES ('v','m','Лес',1,NULL,'Ёлка',0,'лес елка',1)""")
                sql.query(AnnotationQuery(text = "лес ёл").page()).use {
                    assertEquals(1, it.count)
                    assertTrue(it.moveToFirst())
                    assertEquals("v", it.getString(it.getColumnIndexOrThrow("id")))
                }
                sql.query(AnnotationQuery(text = "лес отсутствует").page()).use {
                    assertEquals(0, it.count)
                }
                sql.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
                sql.query("PRAGMA integrity_check").use {
                    assertTrue(it.moveToFirst()); assertEquals("ok", it.getString(0))
                }
            } finally { migrated.close() }
        } finally { context.deleteDatabase(name) }
    }
}

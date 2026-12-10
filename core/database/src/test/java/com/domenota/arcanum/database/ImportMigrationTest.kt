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
class ImportMigrationTest {
    @Test fun migrateRealV1SchemaWithoutLosingCatalogOrLinks() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "import-migration-test.db"
        context.deleteDatabase(name)
        try {
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
                old.execSQL("PRAGMA foreign_keys = ON")
                old.execSQL("""CREATE TABLE IF NOT EXISTS `media` (`id` TEXT NOT NULL, `kind` TEXT NOT NULL, `storageName` TEXT NOT NULL, `title` TEXT NOT NULL, `originalName` TEXT NOT NULL, `mimeType` TEXT NOT NULL, `sizeBytes` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, `categoryId` TEXT, `description` TEXT NOT NULL, `sha256` TEXT, `createdAt` INTEGER, `durationMs` INTEGER, `width` INTEGER, `height` INTEGER, `pageCount` INTEGER, `favorite` INTEGER NOT NULL, `trashedAt` INTEGER, `positionMs` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )""")
                old.execSQL("""CREATE INDEX IF NOT EXISTS `index_media_categoryId` ON `media` (`categoryId`)""")
                old.execSQL("""CREATE INDEX IF NOT EXISTS `index_media_trashedAt_addedAt_id` ON `media` (`trashedAt`, `addedAt`, `id`)""")
                old.execSQL("""CREATE INDEX IF NOT EXISTS `index_media_sha256` ON `media` (`sha256`)""")
                old.execSQL("""CREATE TABLE IF NOT EXISTS `categories` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, PRIMARY KEY(`id`))""")
                old.execSQL("""CREATE TABLE IF NOT EXISTS `tags` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `normalizedName` TEXT NOT NULL, PRIMARY KEY(`id`))""")
                old.execSQL("""CREATE UNIQUE INDEX IF NOT EXISTS `index_tags_normalizedName` ON `tags` (`normalizedName`)""")
                old.execSQL("""CREATE TABLE IF NOT EXISTS `media_tags` (`mediaId` TEXT NOT NULL, `tagId` TEXT NOT NULL, PRIMARY KEY(`mediaId`, `tagId`), FOREIGN KEY(`mediaId`) REFERENCES `media`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`tagId`) REFERENCES `tags`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )""")
                old.execSQL("""CREATE INDEX IF NOT EXISTS `index_media_tags_tagId` ON `media_tags` (`tagId`)""")
                old.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
                old.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '1c76c658b96569471ead5ff11e4cc146')")
                old.execSQL("INSERT INTO categories VALUES ('c', 'Архив')")
                old.execSQL("INSERT INTO tags VALUES ('t', 'Тег', 'тег')")
                old.execSQL("""INSERT INTO media (id,kind,storageName,title,originalName,mimeType,sizeBytes,addedAt,categoryId,description,favorite,positionMs)
                    VALUES ('m','VIDEO','m.bin','Видео','m.mp4','video/mp4',5000000000,1,'c','',1,42)""")
                old.execSQL("INSERT INTO media_tags VALUES ('m','t')")
                old.version = 1
            }
            val migrated = Room.databaseBuilder(context, CatalogDatabase::class.java, name)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16).build()
            try {
                    val saved = migrated.mediaDao().find("m")!!
                    assertEquals(5_000_000_000L, saved.sizeBytes)
                    assertEquals("c", saved.categoryId)
                    assertEquals(42L, saved.positionMs)
                    assertTrue(saved.favorite)
                    assertEquals(listOf("t"), migrated.organizationDao().tagIds("m"))
                    assertNull(migrated.importDao().claimNext())
            } finally { migrated.close() }
        } finally { context.deleteDatabase(name) }
    }
}

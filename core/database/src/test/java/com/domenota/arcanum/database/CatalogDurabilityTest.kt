package com.domenota.arcanum.database

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import org.robolectric.shadows.ShadowSQLiteConnection

/** Checks actual on-disk production configuration, not a power-loss simulation. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class CatalogDurabilityTest {
    @Before fun realRollbackJournal() {
        // Robolectric deliberately defaults to MEMORY/OFF for speed, unlike Android.
        // Keep OFF as input so the production callback must actively enable EXTRA.
        ShadowSQLiteConnection.setDefaultJournalMode("TRUNCATE")
    }

    @Test fun productionOpenRequiresSynchronousExtraOnEveryOpen() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("arcanum-catalog.db")
        repeat(2) {
            val db = CatalogDatabase.open(context)
            try {
                db.openHelper.writableDatabase.query("PRAGMA synchronous").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("A committed import must be fsynced before any future source deletion", 3, cursor.getInt(0))
                }
                assertFalse("Single-connection durability policy must disable WAL", db.openHelper.writableDatabase.isWriteAheadLoggingEnabled)
            } finally { db.close() }
        }
    }

    @Test fun unsupportedJournalFailsClosedWithoutErasingExistingCatalog() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("arcanum-catalog.db")
        var db = CatalogDatabase.open(context)
        try {
            db.mediaDao().insert(MediaEntity("saved", "IMAGE", "saved.bin", "Фото", "image.jpg", "image/jpeg", 42L, 1L))
            db.close()
            ShadowSQLiteConnection.setDefaultJournalMode("MEMORY")
            db = CatalogDatabase.open(context)
            assertThrows(IllegalStateException::class.java) { db.openHelper.writableDatabase }
            db.close()
            ShadowSQLiteConnection.setDefaultJournalMode("TRUNCATE")
            db = CatalogDatabase.open(context)
            assertEquals(42L, db.mediaDao().find("saved")!!.sizeBytes)
        } finally { db.close() }
    }

    @Test fun reopeningKeepsCommittedCatalogAndQueueCheckpoint() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("arcanum-catalog.db")
        var db = CatalogDatabase.open(context)
        val bytes = 5L * 1024 * 1024 * 1024
        val sha = "a".repeat(64)
        try {
            val dao = db.importDao()
            dao.enqueue(ImportBatchEntity("durability", ImportMode.MOVE.name, 1L),
                listOf(ImportItemEntity("item", "durability", 0, "content://fixture/item", "fixture.mp4", "video/mp4", "VIDEO", bytes)))
            assertNotNull(dao.claimNext())
            dao.markVerified("item", bytes, sha)
            dao.commitVerified("item", 2L)
            db.close()
            db = CatalogDatabase.open(context)
            val row = db.importDao().item("item")!!
            assertEquals("CATALOG_COMMITTED", row.state)
            assertEquals(bytes, row.verifiedSize)
            assertEquals(sha, db.importDao().findMedia("item")!!.sha256)
            assertEquals(bytes, db.importDao().findMedia("item")!!.sizeBytes)
            // Metadata uses Long. This does not create or test a physical 5 GiB file.
        } finally { db.close() }
    }
}

package com.domenota.arcanum

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.domenota.arcanum.database.CatalogDatabase
import com.domenota.arcanum.database.ImportMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class ImportSourcesTest {
    private fun source(id: String, size: Long?) =
        ImportSource("content://test/$id", "$id.pdf", "application/pdf", size, SourceKind.PDF)

    @Test fun onlySupportedConcreteMimeTypesAreAccepted() {
        assertEquals(SourceKind.IMAGE, sourceKind("image/jpeg"))
        assertEquals(SourceKind.VIDEO, sourceKind("video/mp4"))
        assertEquals(SourceKind.PDF, sourceKind("Application/PDF"))
        assertNull(sourceKind("image/*"))
        assertNull(sourceKind("video/"))
        assertNull(sourceKind("application/zip"))
        assertNull(sourceKind(null))
        assertTrue(runCatching { ImportSource("file:///data/local", "a.pdf", "application/pdf", 1, SourceKind.PDF) }.isFailure)
        assertTrue(runCatching { source("a", -1) }.isFailure)
    }

    @Test fun summaryKeepsLongBytesAndUnknownSizesSeparate() {
        val summary = summarizeSources(listOf(source("a", 5_000_000_000L), source("b", null), source("c", 2L)))
        assertEquals(SourceSummary(3, 5_000_000_002L, 1, false), summary)
        assertEquals(SourceSummary(2, Long.MAX_VALUE, 0, true),
            summarizeSources(listOf(source("a", Long.MAX_VALUE), source("b", 1))))
    }

    @Test fun pickerUsesOpenDocumentAndOnlyReadGrant() {
        val intent = documentPickerIntent()
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, intent.action)
        assertTrue(intent.hasCategory(Intent.CATEGORY_OPENABLE))
        assertTrue(intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false))
        assertArrayEquals(arrayOf("image/*", "video/*", "application/pdf"),
            intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES))
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals(0, intent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    }

    @Test fun movePickerMayRequestScopedWriteButDefaultIsReadOnly() {
        val intent=documentPickerIntent(allowMoveWrite=true)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION!=0)
        assertTrue(intent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION!=0)
        assertTrue(intent.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION!=0)
        assertTrue(intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE,false))
        assertEquals(0,documentPickerIntent().flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    }

    @Test fun resultDeduplicatesDataAndClipItemsInOrder() {
        val a = Uri.parse("content://test/a")
        val b = Uri.parse("content://test/b")
        val intent = Intent().apply {
            data = a
            clipData = ClipData.newRawUri("selection", a).apply {
                addItem(ClipData.Item(b))
                addItem(ClipData.Item(a))
            }
        }
        assertEquals(listOf(a, b), documentResultUris(intent))
        assertTrue(documentResultUris(Intent()).isEmpty())
    }

    @Test fun lockedGalleryAndDocumentsFailBeforeQuery() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertTrue(runCatching { GallerySources(context) { false }.scopes() }.exceptionOrNull() is ImportAccessDenied)
        assertTrue(runCatching { DocumentSources(context) { false }.readResult(Intent()) }.exceptionOrNull() is ImportAccessDenied)
    }

    @Test fun sameRequestIsIdempotentEvenAfterProcessingStarts() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), CatalogDatabase::class.java).build()
        try {
            val dao = db.importDao()
            val queue = ImportSelectionQueue(dao, { true })
            val sources = listOf(source("a", 9L), source("b", null))
            val id = queue.enqueue(sources, ImportMode.COPY, "confirmed-request")
            val before = dao.items(id)
            dao.claimNext(id)
            assertEquals(id, queue.enqueue(sources, ImportMode.COPY, id))
            val after = dao.items(id)
            assertEquals(before.map { it.id }, after.map { it.id })
            assertEquals("COPYING", after[0].state)
            assertEquals("QUEUED", after[1].state)
        } finally { db.close() }
    }

    @Test fun changedReplayCannotOverwriteOriginalBatch() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), CatalogDatabase::class.java).build()
        try {
            val dao = db.importDao()
            val queue = ImportSelectionQueue(dao, { true })
            val original = listOf(source("a", 9L))
            val id = queue.enqueue(original, ImportMode.MOVE, "confirmed-request")
            val before = dao.items(id)
            assertTrue(runCatching { queue.enqueue(original, ImportMode.COPY, id) }.isFailure)
            assertTrue(runCatching { queue.enqueue(listOf(source("b", 9L)), ImportMode.MOVE, id) }.isFailure)
            assertEquals(before, dao.items(id))
            assertEquals("MOVE", dao.batch(id)!!.mode)
            assertTrue(runCatching { ImportSelectionQueue(dao, { false }).enqueue(original, ImportMode.MOVE, id) }
                .exceptionOrNull() is ImportAccessDenied)
        } finally { db.close() }
    }

    @Test fun selectionEnqueuesStableDistinctRowsAndDefaultsToMove() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), CatalogDatabase::class.java).build()
        try {
            val a = source("a", 5_000_000_000L)
            val b = source("b", null)
            val queue = ImportSelectionQueue(db.importDao(), { true }, { 7L })
            val id = queue.enqueue(listOf(a, b, a))
            assertEquals(ImportMode.MOVE.name, db.importDao().batch(id)!!.mode)
            val items = db.importDao().items(id)
            assertEquals(listOf(a.uri, b.uri), items.map { it.sourceUri })
            assertEquals(listOf(0, 1), items.map { it.ordinal })
            assertEquals(5_000_000_000L, items[0].expectedSize)
            assertNull(items[1].expectedSize)
            assertEquals(2, items.map { it.id }.distinct().size)
            val copy = queue.enqueue(listOf(b), ImportMode.COPY)
            assertEquals(ImportMode.COPY.name, db.importDao().batch(copy)!!.mode)
            assertTrue(runCatching {
                ImportSelectionQueue(db.importDao(), { false }).enqueue(listOf(a))
            }.exceptionOrNull() is ImportAccessDenied)
        } finally { db.close() }
    }
}

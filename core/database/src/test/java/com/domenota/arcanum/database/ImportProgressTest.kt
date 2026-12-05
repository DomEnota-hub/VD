package com.domenota.arcanum.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class ImportProgressTest {
    private lateinit var db: CatalogDatabase
    private val dao get() = db.importDao()
    @Before fun create() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), CatalogDatabase::class.java).build()
    }
    @After fun close() = db.close()
    private fun row(id: String, ordinal: Int, state: String = "QUEUED", size: Long? = 5_000_000_000L) =
        ImportItemEntity(id, "batch", ordinal, "content://test/$id", "$id.mp4", "video/mp4", "VIDEO", size,
            state = state, verifiedSize = if (state in setOf("VERIFIED", "CATALOG_COMMITTED", "COMPLETED", "SOURCE_RETAINED")) size else null)
    private suspend fun progress() = withTimeout(5_000) { requireNotNull(dao.observeProgress("batch").first()) }

    @Test fun persistedSummarySeparatesRetainedMoveAndUnknownBytesFromSuccess() = runBlocking {
        dao.insertBatch(ImportBatchEntity("batch", "MOVE", 1))
        dao.insertItems(listOf(row("saved", 0, "SOURCE_RETAINED"), row("copied", 1, "COMPLETED"),
            row("failed", 2, "FAILED"), row("unknown", 3, size = null),
            row("duplicate", 4, "DUPLICATE_PENDING"), row("verified", 5, "VERIFIED")))
        val value = progress()
        assertEquals(6, value.totalCount)
        assertEquals(1, value.retainedCount)
        assertEquals(1, value.completedCount)
        assertEquals(1, value.failedCount)
        assertEquals(1, value.queuedCount)
        assertEquals(1, value.duplicateCount)
        assertEquals(2, value.moveWaitingCount)
        assertEquals(1, value.verifiedCount)
        assertEquals(0, value.copyingCount)
        assertEquals(0, value.committedCount)
        assertEquals(25_000_000_000L, value.knownSourceBytes)
        assertEquals(1, value.unknownSizeCount)
        assertEquals(10_000_000_000L, value.publishedBytes)
        assertEquals("MOVE", value.mode)
        assertNull(dao.observeProgress("missing").first())
    }

    @Test fun observedSummaryReflectsDurableTransitionAndPauseAfterReopenSubscription() = runBlocking {
        dao.enqueue(ImportBatchEntity("batch", "COPY", 1), listOf(row("one", 0, size = null)))
        assertEquals(1, progress().queuedCount)
        dao.claimNext()
        assertEquals(1, progress().copyingCount)
        dao.markVerified("one", 5_000_000_000L, "a".repeat(64))
        dao.commitVerified("one", 2)
        val committed = progress()
        assertEquals(1, committed.committedCount)
        assertEquals(0, committed.completedCount)
        assertEquals(5_000_000_000L, committed.publishedBytes)
        assertEquals(0L, committed.knownSourceBytes)
        assertEquals(1, committed.unknownSizeCount)
        dao.finishCopy("one")
        dao.pauseBatch("batch")
        val finished = progress()
        assertEquals(1, finished.completedCount)
        assertEquals(0, finished.committedCount)
        assertEquals("PAUSED", finished.runState)
        assertEquals(5_000_000_000L, finished.publishedBytes)
    }

    @Test fun recentBatchesAreBoundedAndDeterministicallyOrdered() = runBlocking {
        dao.insertBatch(ImportBatchEntity("a", "COPY", 1))
        dao.insertBatch(ImportBatchEntity("b", "COPY", 2))
        dao.insertBatch(ImportBatchEntity("c", "MOVE", 2))
        assertEquals(listOf("c", "b"), dao.observeRecentBatches(2).first().map { it.id })
        assertTrue(runCatching { dao.observeRecentBatches(201) }.isFailure)
    }

    @Test fun expandingHistoryAndSummaryIncludeOlderBatches() = runBlocking {
        repeat(205){dao.insertBatch(ImportBatchEntity("history-$it","COPY",it.toLong()))}
        val rows=dao.observeHistoryBatches(205).first()
        val summaries=dao.observeRecentProgress(205).first()
        assertEquals(205,rows.size)
        assertEquals(rows.map{it.id},summaries.map{it.batchId})
        assertEquals("history-0",rows.last().id)
        assertTrue(summaries.all{it.totalCount==0 && it.unknownSizeCount==0})
    }

    @Test fun batchHistoryCanReachOlderOperationsWithEqualTimestamps() = runBlocking {
        dao.insertBatch(ImportBatchEntity("a", "COPY", 1))
        dao.insertBatch(ImportBatchEntity("b", "COPY", 2))
        dao.insertBatch(ImportBatchEntity("c", "MOVE", 2))
        val first = dao.observeBatchPage(limit = 1).first()
        assertEquals(listOf("c"), first.map { it.id })
        val second = dao.observeBatchPage(first.last(), 1).first()
        assertEquals(listOf("b"), second.map { it.id })
        assertEquals(listOf("a"), dao.observeBatchPage(second.last(), 2).first().map { it.id })
    }

    @Test fun selectedRetryCannotTouchOtherBatchOrCompletedItem() = runBlocking {
        dao.enqueue(ImportBatchEntity("batch", "COPY", 1), listOf(row("one", 0)))
        dao.claimNext("batch")
        dao.failBeforeCommit("one", "SOURCE_PERMISSION")
        assertFalse(dao.retrySelectedFailure("other", "one"))
        assertEquals("FAILED", dao.item("one")!!.state)
        assertTrue(dao.retrySelectedFailure("batch", "one"))
        assertEquals("QUEUED", dao.item("one")!!.state)
        assertFalse(dao.retrySelectedFailure("batch", "one"))
    }

    @Test fun queuePagesAreBoundedStableAndDoNotRepeatRowsAcrossGaps() = runBlocking {
        dao.enqueue(ImportBatchEntity("batch", "MOVE", 1),
            listOf(row("last", 9), row("first", 0), row("middle", 5)))
        val first = dao.pageItems("batch", afterOrdinal = -1, limit = 2)
        assertEquals(listOf("first", "middle"), first.map { it.id })
        assertEquals(listOf("last"), dao.pageItems("batch", first.last().ordinal, 2).map { it.id })
        assertTrue(dao.pageItems("batch", 9, 2).isEmpty())
        assertTrue(dao.pageItems("missing", -1, 2).isEmpty())
        for (limit in listOf(0, -1, 201, Int.MAX_VALUE)) {
            assertTrue(runCatching { dao.pageItems("batch", -1, limit) }.exceptionOrNull() is IllegalArgumentException)
        }
        assertTrue(runCatching { dao.pageItems("batch", -2, 20) }.exceptionOrNull() is IllegalArgumentException)
    }
}

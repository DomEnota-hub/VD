package com.domenota.arcanum.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class ImportDaoTest {
    private lateinit var db: CatalogDatabase
    private val dao get() = db.importDao()
    private val hash = "a".repeat(64)

    @Before fun create() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), CatalogDatabase::class.java).build()
    }
    @After fun close() = db.close()
    private fun batch(id: String = "b", mode: ImportMode = ImportMode.MOVE) =
        ImportBatchEntity(id, mode.name, 1)
    private fun row(id: String = "i", batch: String = "b", ordinal: Int = 0, size: Long? = 5_000_000_000L) =
        ImportItemEntity(id, batch, ordinal, "content://test/$id", "$id.mp4", "video/mp4", "VIDEO", size)

    @Test fun onlyOneConsumerClaimsAndOrderIsStable() = runBlocking<Unit> {
        dao.enqueue(batch(), listOf(row("second", ordinal = 1), row("first")))
        val a = async { dao.claimNext() }
        val b = async { dao.claimNext() }
        assertEquals(listOf("first"), listOfNotNull(a.await(), b.await()).map { it.id })
        assertNull(dao.claimNext())
    }

    @Test fun verifiedCatalogCommitIsAtomicAndKeepsLongSize() = runBlocking<Unit> {
        dao.enqueue(batch(), listOf(row()))
        assertTrue(runCatching { dao.commitVerified("i", 2) }.isFailure)
        dao.claimNext()
        dao.markVerified("i", 5_000_000_000L, hash)
        assertNull(db.mediaDao().find("i"))
        dao.commitVerified("i", 2)
        assertEquals(5_000_000_000L, db.mediaDao().find("i")!!.sizeBytes)
        assertEquals("i.bin", db.mediaDao().find("i")!!.storageName)
        assertEquals("CATALOG_COMMITTED", dao.item("i")!!.state)
        assertEquals(0, dao.finishCopy("i")) // MOVE is not a successful COPY.
        assertEquals(1, dao.retainMoveSource("i", "DELETE_NOT_IMPLEMENTED"))
        assertEquals("SOURCE_RETAINED", dao.item("i")!!.state)
    }

    @Test fun explicitKeepOriginalUnblocksMoveWithoutReportingItMoved() = runBlocking<Unit> {
        dao.enqueue(batch(), listOf(row("one", size = 9), row("two", ordinal = 1, size = 9)))
        dao.claimNext("b")
        dao.markVerified("one", 9, hash)
        dao.commitVerified("one", 2)
        dao.retainMoveSource("one", "SOURCE_DELETE_NOT_ENABLED")
        assertEquals("one", dao.nextMoveConfirmation("b")?.id)
        assertEquals("one", dao.nextMoveRetainable("b")?.id)
        assertNull(dao.claimNext("b"))
        assertEquals(0, dao.skipMoveRemoval("other", "one"))
        assertEquals(1, dao.skipMoveRemoval("b", "one"))
        assertEquals("SOURCE_RETAINED", dao.item("one")?.state)
        assertEquals("MOVE_SOURCE_SKIPPED", dao.item("one")?.errorCode)
        assertNull(dao.nextMoveConfirmation("b"))
        assertNull(dao.nextMoveRetainable("b"))
        assertEquals("two", dao.claimNext("b")?.id)
        assertNotNull(db.mediaDao().find("one"))
    }

    @Test fun conflictingCatalogIdRollsBackQueueCheckpoint() = runBlocking<Unit> {
        dao.enqueue(batch(), listOf(row(size = 9)))
        dao.claimNext()
        dao.markVerified("i", 9, hash)
        db.mediaDao().insert(MediaEntity("i", "VIDEO", "existing.bin", "Original", "original.mp4",
            "video/mp4", 10, 0, sha256 = "b".repeat(64)))
        assertTrue(runCatching { dao.commitVerified("i", 2) }.isFailure)
        assertEquals("VERIFIED", dao.item("i")!!.state)
        assertEquals("existing.bin", db.mediaDao().find("i")!!.storageName)
    }

    @Test fun recoveryNeverRewindsCommittedOrCompletedItems() = runBlocking<Unit> {
        dao.enqueue(batch(mode = ImportMode.COPY), listOf(row("one", size = 9), row("two", ordinal = 1, size = 9),
            row("three", ordinal = 2, size = null)))
        dao.claimNext()
        dao.markVerified("one", 9, hash)
        dao.commitVerified("one", 2)
        assertEquals(1, dao.finishCopy("one"))
        dao.claimNext()
        dao.markVerified("two", 9, hash)
        dao.commitVerified("two", 2)
        dao.claimNext()
        dao.markVerified("three", 6, hash)
        assertEquals(1, dao.recoverInterruptedCopies())
        assertEquals("COMPLETED", dao.item("one")!!.state)
        assertEquals("CATALOG_COMMITTED", dao.item("two")!!.state)
        assertEquals("QUEUED", dao.item("three")!!.state)
        assertNull(dao.item("three")!!.verifiedSha256)
    }

    @Test fun pausedBatchDoesNotClaimNewItemsAndCanResume() = runBlocking<Unit> {
        dao.enqueue(batch(), listOf(row()))
        dao.pauseBatch("b")
        assertNull(dao.claimNext())
        dao.resumeBatch("b")
        assertEquals("i", dao.claimNext()!!.id)
    }

    @Test fun mismatchAndFailedRetryNeverCommitUnverifiedBytes() = runBlocking<Unit> {
        dao.enqueue(batch(), listOf(row(size = 5)))
        dao.claimNext()
        assertTrue(runCatching { dao.markVerified("i", 6, hash) }.isFailure)
        assertTrue(runCatching { dao.markVerified("i", 5, "invalid") }.isFailure)
        assertEquals("COPYING", dao.item("i")!!.state)
        dao.failBeforeCommit("i", "SOURCE_CHANGED")
        assertEquals(0, db.mediaDao().activeCount())
        assertEquals(1, dao.retryFailed("i"))
        assertEquals("i", dao.claimNext()!!.id)
    }

    @Test fun duplicateCheckpointSurvivesRecoveryAndDoesNotBlockOtherQueuedCopies() = runBlocking<Unit> {
        // COPY intentionally continues; MOVE now has a separate backpressure regression.
        dao.enqueue(batch(mode = ImportMode.COPY), listOf(row("one", size = 9), row("two", ordinal = 1, size = 9)))
        dao.claimNext()
        dao.markVerified("one", 9, hash)
        assertEquals(1, dao.markDuplicatePending("one", "DUPLICATE_ACTIVE"))
        assertEquals(0, dao.recoverInterruptedCopies())
        assertEquals("DUPLICATE_PENDING", dao.item("one")!!.state)
        assertEquals(listOf("one"), dao.pendingDuplicates("b", 20, 0).map { it.id })
        assertEquals("two", dao.claimNext()!!.id)
        assertEquals(0, dao.retryFailed("one"))
        assertNull(db.mediaDao().find("one"))
    }

    @Test fun enqueueRejectsDuplicateSourceAndRollsBackInvalidBatch() = runBlocking<Unit> {
        assertTrue(runCatching { dao.enqueue(batch(), listOf(row(), row("j", ordinal = 1).copy(sourceUri = row().sourceUri))) }.isFailure)
        assertNull(dao.batch("b"))
        assertTrue(runCatching { dao.enqueue(batch(), listOf(row(), row("j"))) }.isFailure)
        assertNull(dao.batch("b"))
    }
}

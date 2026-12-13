package com.domenota.arcanum

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.domenota.arcanum.database.CatalogDatabase
import com.domenota.arcanum.database.ImportBatchEntity
import com.domenota.arcanum.database.ImportItemEntity
import com.domenota.arcanum.database.ImportMode
import com.domenota.arcanum.database.MediaEntity
import com.domenota.arcanum.storage.InsufficientStorageException
import com.domenota.arcanum.storage.VerifiedFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Real Room checkpoints; fake streaming boundary, not a provider/device test. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class TransferCoordinatorTest {
    private lateinit var db: CatalogDatabase
    private val dao get() = db.importDao()
    private val hash = "a".repeat(64)
    private var allowed = true
    private var copies = 0
    private var checks = 0
    private var valid = true
    private var candidateValid = true
    private var candidateChecks = 0
    private var duringCopy: suspend (suspend (Long) -> Unit) -> Unit = {}
    private var duringVerify: suspend () -> Unit = {}
    private val files = object : ImportFileAccess {
        override suspend fun copy(row: ImportItemEntity, progress: suspend (Long) -> Unit): VerifiedFile {
            copies++
            duringCopy(progress)
            progress(5_000_000_000L)
            return VerifiedFile("file:///private/${row.id}.bin", 5_000_000_000L, hash)
        }
        override suspend fun verify(row: ImportItemEntity): Boolean {
            checks++
            duringVerify()
            return valid
        }
        override suspend fun verifyCandidate(media: MediaEntity): Boolean {
            candidateChecks++
            return candidateValid
        }
    }

    @Before fun init() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), CatalogDatabase::class.java).build()
        allowed = true
    }
    @After fun close() = db.close()
    private fun coordinator() = TransferCoordinator(dao, files, { allowed }, { 1000L }, { 2L })
    private suspend fun enqueue(mode: ImportMode = ImportMode.COPY, count: Int = 1) {
        dao.enqueue(ImportBatchEntity("b", mode.name, 1),
            (0 until count).map { ImportItemEntity("i$it", "b", it, "content://test/$it",
                "$it.mp4", "video/mp4", "VIDEO", 5_000_000_000L) })
    }

    @Test fun selectedBatchDoesNotRunOrRecoverOtherInterruptedBatch() = runBlocking<Unit> {
        enqueue()
        dao.claimNext() // old batch remains interrupted; do not silently authorize it.
        dao.enqueue(ImportBatchEntity("selected", "COPY", 2), listOf(
            ImportItemEntity("selected-item", "selected", 0, "content://test/selected", "chosen.mp4",
                "video/mp4", "VIDEO", 5_000_000_000L)))
        assertEquals(1, coordinator().drain(batchId = "selected"))
        assertEquals("COPYING", dao.item("i0")!!.state)
        assertNull(db.mediaDao().find("i0"))
        assertEquals("COMPLETED", dao.item("selected-item")!!.state)
        assertEquals(1, copies)
    }

    @Test fun selectedBatchDoesNotFinishOtherCommittedBatch() = runBlocking<Unit> {
        enqueue()
        dao.claimNext()
        dao.markVerified("i0", 5_000_000_000L, hash)
        dao.commitVerified("i0", 2)
        dao.enqueue(ImportBatchEntity("selected", "COPY", 2), listOf(
            ImportItemEntity("selected-item", "selected", 0, "content://test/selected", "chosen.mp4",
                "video/mp4", "VIDEO", 5_000_000_000L)))
        // A stale candidate remains pending; this must not finish the other committed operation.
        candidateValid = false
        coordinator().drain(batchId = "selected")
        assertEquals("CATALOG_COMMITTED", dao.item("i0")!!.state)
        assertEquals(0, checks)
        assertEquals(1, copies)
        assertEquals("DUPLICATE_PENDING", dao.item("selected-item")!!.state)
    }

    @Test fun copyCommitsAndMoveNeverClaimsSourceWasRemoved() = runBlocking<Unit> {
        enqueue(ImportMode.MOVE)
        assertEquals(1, coordinator().drain("b"))
        val row = dao.item("i0")!!
        assertEquals("SOURCE_RETAINED", row.state)
        assertEquals("SOURCE_DELETE_NOT_ENABLED", row.errorCode)
        assertEquals(5_000_000_000L, db.mediaDao().find("i0")!!.sizeBytes)
        assertEquals(0, coordinator().drain("b"))
        assertEquals(1, copies)
    }

    @Test fun completedCopyIsNotRepeatedAndDrainIsBounded() = runBlocking<Unit> {
        enqueue(count = 2)
        assertEquals(1, coordinator().drain("b", 1))
        assertEquals("COMPLETED", dao.item("i0")!!.state)
        assertEquals("QUEUED", dao.item("i1")!!.state)
        assertEquals(1, coordinator().drain("b"))
        assertEquals(2, copies)
        assertEquals(0, coordinator().drain("b"))
    }

    @Test fun lockDuringCopyDoesNotPublishCatalogAndNextSessionReconciles() = runBlocking<Unit> {
        enqueue()
        duringCopy = { progress -> allowed = false; progress(1) }
        val failure = runCatching { coordinator().drain("b") }.exceptionOrNull()
        assertTrue(failure is ImportAccessDenied)
        assertNull(db.mediaDao().find("i0"))
        assertEquals("COPYING", dao.item("i0")!!.state)
        allowed = true
        duringCopy = {}
        coordinator().drain("b")
        assertEquals("COMPLETED", dao.item("i0")!!.state)
    }

    @Test fun pausedCurrentCopyRequeuesWithoutPublishing() = runBlocking<Unit> {
        enqueue()
        duringCopy = { dao.pauseBatch("b") }
        coordinator().drain("b")
        assertEquals("QUEUED", dao.item("i0")!!.state)
        assertNull(db.mediaDao().find("i0"))
        assertEquals(0, coordinator().drain("b"))
        dao.resumeBatch("b")
        duringCopy = {}
        coordinator().drain("b")
        assertEquals("COMPLETED", dao.item("i0")!!.state)
    }

    @Test fun lowSpacePausesBatchBeforeAnotherFileIsClaimed() = runBlocking<Unit> {
        enqueue(count = 2)
        duringCopy = { throw InsufficientStorageException(1, 5_000_000_000L) }
        assertEquals(1, coordinator().drain("b"))
        assertEquals("PAUSED", dao.batch("b")!!.runState)
        assertEquals("FAILED", dao.item("i0")!!.state)
        assertEquals("LOW_SPACE", dao.item("i0")!!.errorCode)
        assertEquals("QUEUED", dao.item("i1")!!.state)
        assertEquals(1, copies)
        assertEquals(0, db.mediaDao().activeCount())
        // Explicit retry/resume after space was made available, never automatic.
        duringCopy = {}
        dao.retryFailed("i0")
        dao.resumeBatch("b")
        assertEquals(1, coordinator().drain("b", 1))
        assertEquals("COMPLETED", dao.item("i0")!!.state)
        assertEquals("QUEUED", dao.item("i1")!!.state)
    }

    @Test fun lowSpaceAndPermissionFailuresAreNotSuccess() = runBlocking<Unit> {
        enqueue(count = 2)
        duringCopy = { throw InsufficientStorageException(1, 5_000_000_000L) }
        coordinator().drain("b", 1)
        assertEquals("LOW_SPACE", dao.item("i0")!!.errorCode)
        assertEquals("PAUSED", dao.batch("b")!!.runState)
        dao.resumeBatch("b") // Explicit continuation, not an automatic restart.
        duringCopy = { throw SecurityException("synthetic") }
        coordinator().drain("b")
        assertEquals("SOURCE_PERMISSION", dao.item("i1")!!.errorCode)
        assertEquals(0, db.mediaDao().activeCount())
    }

    @Test fun committedRecoveryChecksPrivateBytesWithoutCopyingSourceAgain() = runBlocking<Unit> {
        enqueue()
        dao.claimNext()
        dao.markVerified("i0", 5_000_000_000L, hash)
        dao.commitVerified("i0", 2)
        coordinator().drain("b")
        assertEquals("COMPLETED", dao.item("i0")!!.state)
        assertEquals(0, copies)
        assertEquals(1, checks)
    }

    @Test fun corruptedCommittedFileRemainsFlaggedAndIsNotAutomaticallyRetried() = runBlocking<Unit> {
        enqueue()
        dao.claimNext()
        dao.markVerified("i0", 5_000_000_000L, hash)
        dao.commitVerified("i0", 2)
        valid = false
        coordinator().drain("b")
        assertEquals("CATALOG_COMMITTED", dao.item("i0")!!.state)
        assertEquals("PRIVATE_FILE_UNVERIFIED", dao.item("i0")!!.errorCode)
        assertEquals(0, coordinator().drain("b"))
        assertEquals(1, checks)
        assertEquals(0, copies)
        valid = true
        dao.retryCommittedVerification("i0")
        coordinator().drain("b")
        assertEquals("COMPLETED", dao.item("i0")!!.state)
    }

    private suspend fun existing(id: String = "existing", size: Long = 5_000_000_000L,
                                 sha: String = hash, trashedAt: Long? = null) {
        db.mediaDao().insert(MediaEntity(id, "VIDEO", "$id.bin", "Existing", "different-name.mp4",
            "video/mp4", size, 1, sha256 = sha, trashedAt = trashedAt))
    }

    @Test fun sameContentDifferentNameWaitsForExplicitResolution() = runBlocking<Unit> {
        existing()
        enqueue(ImportMode.MOVE)
        coordinator().drain("b")
        val row = dao.item("i0")!!
        assertEquals("DUPLICATE_PENDING", row.state)
        assertEquals("DUPLICATE_ACTIVE", row.errorCode)
        assertEquals(hash, row.verifiedSha256)
        assertNull(db.mediaDao().find("i0"))
        assertEquals(1, db.mediaDao().activeCount())
        assertEquals(1, candidateChecks)
        assertEquals(0, coordinator().drain("b"))
        assertEquals(1, copies)
    }

    @Test fun duplicateInTrashIsNotAutomaticallyRestoredOrRemoved() = runBlocking<Unit> {
        existing(trashedAt = 42L)
        enqueue()
        coordinator().drain("b")
        assertEquals("DUPLICATE_IN_TRASH", dao.item("i0")!!.errorCode)
        assertEquals(42L, db.mediaDao().find("existing")!!.trashedAt)
        assertEquals(0, db.mediaDao().activeCount())
    }

    @Test fun sameHashButDifferentSizeIsNotAContentMatch() = runBlocking<Unit> {
        existing(size = 7L)
        enqueue()
        coordinator().drain("b")
        assertEquals("COMPLETED", dao.item("i0")!!.state)
        assertEquals(0, candidateChecks)
    }

    @Test fun staleCatalogHashDoesNotClassifyUnverifiedBytesAsDuplicate() = runBlocking<Unit> {
        existing()
        candidateValid = false
        enqueue()
        coordinator().drain("b")
        assertEquals("DUPLICATE_PENDING", dao.item("i0")!!.state)
        assertEquals("DUPLICATE_UNVERIFIED", dao.item("i0")!!.errorCode)
        assertNull(db.mediaDao().find("i0"))
        assertEquals(1, db.mediaDao().activeCount())
    }

    @Test fun duplicateWithinBatchDoesNotCreateSecondCatalogEntry() = runBlocking<Unit> {
        enqueue(count = 2)
        coordinator().drain("b")
        assertEquals("COMPLETED", dao.item("i0")!!.state)
        assertEquals("DUPLICATE_PENDING", dao.item("i1")!!.state)
        assertEquals(1, db.mediaDao().activeCount())
    }

    @Test fun automaticPolicyCanResolveFirstConflictBeforeClaimingNextItem() = runBlocking<Unit> {
        enqueue(count = 3)
        val c = coordinator()
        var conflict: String? = null
        assertEquals(2,c.drain("b",batchCopy=true,onDuplicate={conflict=it}))
        assertEquals("i1",conflict)
        assertEquals("DUPLICATE_PENDING",dao.item("i1")!!.state)
        assertEquals("QUEUED",dao.item("i2")!!.state)
        c.keepBothDuplicate(dao.item("i1")!!)
        assertEquals(1,c.drain("b",batchCopy=true,onDuplicate={conflict=it}))
        assertEquals("i2",conflict)
    }

    @Test fun moveStopsAfterOneRetainedFileEvenWhenExplicitlyDrainedAgain() = runBlocking<Unit> {
        enqueue(ImportMode.MOVE, 3)
        val c = coordinator()
        assertEquals(1, c.drain("b"))
        assertEquals("SOURCE_RETAINED", dao.item("i0")!!.state)
        assertEquals("QUEUED", dao.item("i1")!!.state)
        assertEquals(0, c.drain("b"))
        assertEquals(0, dao.claim("i1"))
        assertEquals(1, copies)
    }

    @Test fun moveStopsAtUnresolvedDuplicateWithoutCopyingNextItem() = runBlocking<Unit> {
        existing()
        enqueue(ImportMode.MOVE, 2)
        val c = coordinator()
        assertEquals(1, c.drain("b"))
        assertEquals("DUPLICATE_PENDING", dao.item("i0")!!.state)
        assertEquals("QUEUED", dao.item("i1")!!.state)
        assertEquals(0, c.drain("b"))
        assertEquals(1, copies)
    }

    @Test fun explicitKeepBothCopyPublishesExistingVerifiedBytesWithoutCopyingAgain() = runBlocking<Unit> {
        existing()
        enqueue()
        val c = coordinator()
        c.drain("b")
        val old = db.mediaDao().find("existing")
        val pending = dao.item("i0")!!
        c.keepBothDuplicate(pending)
        assertEquals(old, db.mediaDao().find("existing"))
        assertEquals("i0.bin", db.mediaDao().find("i0")!!.storageName)
        assertEquals(hash, db.mediaDao().find("i0")!!.sha256)
        assertEquals("COMPLETED", dao.item("i0")!!.state)
        assertEquals(2, db.mediaDao().activeCount())
        assertEquals(1, copies)
        assertEquals(1, checks)
        assertTrue(runCatching { c.keepBothDuplicate(pending) }.isFailure)
    }

    @Test fun keepBothMovePreservesTrashAndDoesNotQualifyForSourceRemoval() = runBlocking<Unit> {
        existing(trashedAt = 42L)
        enqueue(ImportMode.MOVE)
        val c = coordinator()
        c.drain("b")
        c.keepBothDuplicate(dao.item("i0")!!)
        assertEquals(42L, db.mediaDao().find("existing")!!.trashedAt)
        assertEquals(1, db.mediaDao().activeCount())
        val row = dao.item("i0")!!
        assertEquals("SOURCE_RETAINED", row.state)
        assertEquals("DUPLICATE_KEEP_BOTH_SOURCE_RETAINED", row.errorCode)
        assertEquals(1, copies)
    }

    @Test fun unverifiedExistingCandidateIsNotOverwrittenByExplicitKeepBoth() = runBlocking<Unit> {
        existing()
        candidateValid = false
        enqueue()
        val c = coordinator()
        c.drain("b")
        val old = db.mediaDao().find("existing")
        val pending = dao.item("i0")!!
        assertEquals("DUPLICATE_UNVERIFIED", pending.errorCode)
        c.keepBothDuplicate(pending)
        assertEquals(old, db.mediaDao().find("existing"))
        assertEquals("COMPLETED", dao.item("i0")!!.state)
    }

    @Test fun corruptIncomingDuplicateDoesNotPublishOrModifyConflict() = runBlocking<Unit> {
        existing()
        enqueue()
        val c = coordinator()
        c.drain("b")
        val pending = dao.item("i0")!!
        valid = false
        assertTrue(runCatching { c.keepBothDuplicate(pending) }.isFailure)
        assertEquals(pending, dao.item("i0"))
        assertNull(db.mediaDao().find("i0"))
        assertEquals(1, copies)
    }

    @Test fun lockOrPauseDuringDuplicateVerificationLeavesPending() = runBlocking<Unit> {
        existing()
        enqueue()
        val c = coordinator()
        c.drain("b")
        val pending = dao.item("i0")!!
        duringVerify = { allowed = false }
        assertTrue(runCatching { c.keepBothDuplicate(pending) }.exceptionOrNull() is CancellationException)
        assertEquals(pending, dao.item("i0"))
        assertNull(db.mediaDao().find("i0"))
        allowed = true
        duringVerify = { dao.pauseBatch("b") }
        assertTrue(runCatching { c.keepBothDuplicate(pending) }.isFailure)
        assertEquals(pending, dao.item("i0"))
        assertNull(db.mediaDao().find("i0"))
        assertEquals("PAUSED", dao.batch("b")!!.runState)
    }

    @Test fun staleConflictOrCatalogIdCollisionCannotPublish() = runBlocking<Unit> {
        existing()
        enqueue()
        val c = coordinator()
        c.drain("b")
        val pending = dao.item("i0")!!
        assertTrue(runCatching { c.keepBothDuplicate(pending.copy(errorCode = "DUPLICATE_IN_TRASH")) }.isFailure)
        assertEquals(0, checks)
        existing(id = "i0", size = 9L, sha = "b".repeat(64))
        val before = db.mediaDao().find("i0")
        assertTrue(runCatching { c.keepBothDuplicate(pending) }.isFailure)
        assertEquals(before, db.mediaDao().find("i0"))
        assertEquals(pending, dao.item("i0"))
    }

    @Test fun noAuthorizationCannotClaimOrRecoverRows() = runBlocking<Unit> {
        enqueue()
        allowed = false
        assertTrue(runCatching { coordinator().drain("b") }.exceptionOrNull() is CancellationException)
        assertEquals("QUEUED", dao.item("i0")!!.state)
        assertEquals(0, copies)
    }
    @Test fun failedCopyEmitsOnlyStableReasonAndNeverPublishesMedia()=runBlocking<Unit>{
        enqueue()
        duringCopy={throw SecurityException("synthetic private source name")}
        val events=mutableListOf<Pair<String,Long>>()
        coordinator().apply{onItemFailure={batch,reason->events.add(batch to reason)}}.drain("b")
        assertEquals(listOf("b" to 3L),events)
        assertEquals("FAILED",dao.item("i0")!!.state)
        assertNull(db.mediaDao().find("i0"))
    }

}

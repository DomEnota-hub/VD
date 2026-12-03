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
    private val files = object : ImportFileAccess {
        override suspend fun copy(row: ImportItemEntity, progress: suspend (Long) -> Unit): VerifiedFile {
            copies++
            duringCopy(progress)
            progress(5_000_000_000L)
            return VerifiedFile("file:///private/${row.id}.bin", 5_000_000_000L, hash)
        }
        override suspend fun verify(row: ImportItemEntity): Boolean {
            checks++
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

    @Test fun copyCommitsAndMoveNeverClaimsSourceWasRemoved() = runBlocking<Unit> {
        enqueue(ImportMode.MOVE)
        assertEquals(1, coordinator().drain())
        val row = dao.item("i0")!!
        assertEquals("SOURCE_RETAINED", row.state)
        assertEquals("SOURCE_DELETE_NOT_ENABLED", row.errorCode)
        assertEquals(5_000_000_000L, db.mediaDao().find("i0")!!.sizeBytes)
        assertEquals(0, coordinator().drain())
        assertEquals(1, copies)
    }

    @Test fun completedCopyIsNotRepeatedAndDrainIsBounded() = runBlocking<Unit> {
        enqueue(count = 2)
        assertEquals(1, coordinator().drain(1))
        assertEquals("COMPLETED", dao.item("i0")!!.state)
        assertEquals("QUEUED", dao.item("i1")!!.state)
        assertEquals(1, coordinator().drain())
        assertEquals(2, copies)
        assertEquals(0, coordinator().drain())
    }

    @Test fun lockDuringCopyDoesNotPublishCatalogAndNextSessionReconciles() = runBlocking<Unit> {
        enqueue()
        duringCopy = { progress -> allowed = false; progress(1) }
        val failure = runCatching { coordinator().drain() }.exceptionOrNull()
        assertTrue(failure is ImportAccessDenied)
        assertNull(db.mediaDao().find("i0"))
        assertEquals("COPYING", dao.item("i0")!!.state)
        allowed = true
        duringCopy = {}
        coordinator().drain()
        assertEquals("COMPLETED", dao.item("i0")!!.state)
    }

    @Test fun pausedCurrentCopyRequeuesWithoutPublishing() = runBlocking<Unit> {
        enqueue()
        duringCopy = { dao.pauseBatch("b") }
        coordinator().drain()
        assertEquals("QUEUED", dao.item("i0")!!.state)
        assertNull(db.mediaDao().find("i0"))
        assertEquals(0, coordinator().drain())
        dao.resumeBatch("b")
        duringCopy = {}
        coordinator().drain()
        assertEquals("COMPLETED", dao.item("i0")!!.state)
    }

    @Test fun lowSpaceAndPermissionFailuresAreNotSuccess() = runBlocking<Unit> {
        enqueue(count = 2)
        duringCopy = { throw InsufficientStorageException(1, 5_000_000_000L) }
        coordinator().drain(1)
        assertEquals("LOW_SPACE", dao.item("i0")!!.errorCode)
        duringCopy = { throw SecurityException("synthetic") }
        coordinator().drain()
        assertEquals("SOURCE_PERMISSION", dao.item("i1")!!.errorCode)
        assertEquals(0, db.mediaDao().activeCount())
    }

    @Test fun committedRecoveryChecksPrivateBytesWithoutCopyingSourceAgain() = runBlocking<Unit> {
        enqueue()
        dao.claimNext()
        dao.markVerified("i0", 5_000_000_000L, hash)
        dao.commitVerified("i0", 2)
        coordinator().drain()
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
        coordinator().drain()
        assertEquals("CATALOG_COMMITTED", dao.item("i0")!!.state)
        assertEquals("PRIVATE_FILE_UNVERIFIED", dao.item("i0")!!.errorCode)
        assertEquals(0, coordinator().drain())
        assertEquals(1, checks)
        assertEquals(0, copies)
        valid = true
        dao.retryCommittedVerification("i0")
        coordinator().drain()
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
        coordinator().drain()
        val row = dao.item("i0")!!
        assertEquals("DUPLICATE_PENDING", row.state)
        assertEquals("DUPLICATE_ACTIVE", row.errorCode)
        assertEquals(hash, row.verifiedSha256)
        assertNull(db.mediaDao().find("i0"))
        assertEquals(1, db.mediaDao().activeCount())
        assertEquals(1, candidateChecks)
        assertEquals(0, coordinator().drain())
        assertEquals(1, copies)
    }

    @Test fun duplicateInTrashIsNotAutomaticallyRestoredOrRemoved() = runBlocking<Unit> {
        existing(trashedAt = 42L)
        enqueue()
        coordinator().drain()
        assertEquals("DUPLICATE_IN_TRASH", dao.item("i0")!!.errorCode)
        assertEquals(42L, db.mediaDao().find("existing")!!.trashedAt)
        assertEquals(0, db.mediaDao().activeCount())
    }

    @Test fun sameHashButDifferentSizeIsNotAContentMatch() = runBlocking<Unit> {
        existing(size = 7L)
        enqueue()
        coordinator().drain()
        assertEquals("COMPLETED", dao.item("i0")!!.state)
        assertEquals(0, candidateChecks)
    }

    @Test fun staleCatalogHashDoesNotClassifyUnverifiedBytesAsDuplicate() = runBlocking<Unit> {
        existing()
        candidateValid = false
        enqueue()
        coordinator().drain()
        assertEquals("DUPLICATE_PENDING", dao.item("i0")!!.state)
        assertEquals("DUPLICATE_UNVERIFIED", dao.item("i0")!!.errorCode)
        assertNull(db.mediaDao().find("i0"))
        assertEquals(1, db.mediaDao().activeCount())
    }

    @Test fun duplicateWithinBatchDoesNotCreateSecondCatalogEntry() = runBlocking<Unit> {
        enqueue(count = 2)
        coordinator().drain()
        assertEquals("COMPLETED", dao.item("i0")!!.state)
        assertEquals("DUPLICATE_PENDING", dao.item("i1")!!.state)
        assertEquals(1, db.mediaDao().activeCount())
    }

    @Test fun noAuthorizationCannotClaimOrRecoverRows() = runBlocking<Unit> {
        enqueue()
        allowed = false
        assertTrue(runCatching { coordinator().drain() }.exceptionOrNull() is CancellationException)
        assertEquals("QUEUED", dao.item("i0")!!.state)
        assertEquals(0, copies)
    }
}

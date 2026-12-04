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
class SourceRemovalDaoTest {
    private lateinit var db: CatalogDatabase
    private val imports get() = db.importDao()
    private val journal get() = db.sourceRemovalDao()
    private val size = 5_000_000_000L
    private val sha = "a".repeat(64)
    private val uri = "content://media/external/video/media/123"
    private val proof get() = SourceRemovalProof(uri, "external/video/123",
        SourceRemovalRoute.MEDIASTORE, size, sha, "i.bin", size, sha)

    @Before fun create() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),
            CatalogDatabase::class.java).build()
    }
    @After fun close() = db.close()

    private suspend fun prepare(mode: ImportMode = ImportMode.MOVE, finish: Boolean = true,
                                duplicate: Boolean = false) {
        imports.enqueue(ImportBatchEntity("b", mode.name, 1),
            listOf(ImportItemEntity("i", "b", 0, uri, "i.mp4", "video/mp4", "VIDEO", size)))
        imports.claimNext()
        imports.markVerified("i", size, sha)
        if (duplicate) {
            imports.markDuplicatePending("i", "DUPLICATE_ACTIVE")
            return
        }
        imports.commitVerified("i", 2)
        if (finish) {
            if (mode == ImportMode.MOVE) imports.retainMoveSource("i", "SOURCE_DELETE_NOT_ENABLED")
            else imports.finishCopy("i")
        }
    }

    @Test fun intentPersistsLongEvidenceWithoutChangingCatalogOrQueue() = runBlocking<Unit> {
        prepare()
        val before = db.mediaDao().find("i")
        journal.recordIntent("attempt", "i", proof, 3)
        val saved = journal.forItem("i")!!
        assertEquals("REQUESTED", saved.state)
        assertEquals(size, saved.verifiedSize)
        assertEquals(uri, saved.sourceUri)
        assertEquals(sha, saved.verifiedSha256)
        assertEquals(before, db.mediaDao().find("i"))
        assertEquals("SOURCE_RETAINED", imports.item("i")!!.state)
    }

    @Test fun copyCannotEnterRemovalJournal() = runBlocking<Unit> {
        prepare(ImportMode.COPY)
        assertTrue(runCatching { journal.recordIntent("a", "i", proof, 3) }.isFailure)
        assertNull(journal.forItem("i"))
    }

    @Test fun committedButNotRetainedCannotEnterJournal() = runBlocking<Unit> {
        prepare(finish = false)
        assertTrue(runCatching { journal.recordIntent("a", "i", proof, 3) }.isFailure)
        assertNull(journal.forItem("i"))
    }

    @Test fun duplicateCannotEnterJournal() = runBlocking<Unit> {
        prepare(duplicate = true)
        assertTrue(runCatching { journal.recordIntent("a", "i", proof, 3) }.isFailure)
        assertNull(journal.forItem("i"))
    }

    @Test fun rejectsChangedFingerprintsWrongUriAndStorageName() = runBlocking<Unit> {
        prepare()
        for (invalid in listOf(proof.copy(sourceSha256 = "b".repeat(64)),
            proof.copy(privateSize = size - 1), proof.copy(sourceUri = "content://media/other"),
            proof.copy(privateStorageName = "other.bin"), proof.copy(sourceIdentity = ""),
            proof.copy(sourceUri = "file:///tmp/i.mp4"),
            proof.copy(sourceSha256 = "b".repeat(64), privateSha256 = "b".repeat(64)))) {
            assertTrue(runCatching { journal.recordIntent("a", "i", invalid, 3) }.isFailure)
            assertNull(journal.forItem("i"))
        }
    }

    @Test fun pausedOrTrashedMaterialCannotEnterJournal() = runBlocking<Unit> {
        prepare()
        imports.pauseBatch("b")
        assertTrue(runCatching { journal.recordIntent("a", "i", proof, 3) }.isFailure)
        imports.resumeBatch("b")
        db.mediaDao().setTrashed("i", 3)
        assertTrue(runCatching { journal.recordIntent("a", "i", proof, 4) }.isFailure)
        assertNull(journal.forItem("i"))
    }

    @Test fun competingIntentsAllowOnlyOneAndTerminalOutcomeCannotBeOverwritten() = runBlocking<Unit> {
        prepare()
        val one = async { runCatching { journal.recordIntent("a", "i", proof, 3) }.isSuccess }
        val two = async { runCatching { journal.recordIntent("b", "i", proof, 3) }.isSuccess }
        assertEquals(1, listOf(one.await(), two.await()).count { it })
        val attempt = journal.forItem("i")!!
        assertTrue(journal.recordOutcome(attempt.id, SourceRemovalOutcome.USER_DENIED, 4))
        assertFalse(journal.recordOutcome(attempt.id, SourceRemovalOutcome.REMOVED_VERIFIED, 5))
        assertEquals("RETAINED", journal.attempt(attempt.id)!!.state)
        assertTrue(runCatching { journal.recordIntent("c", "i", proof, 5) }.isFailure)
        assertEquals("SOURCE_RETAINED", imports.item("i")!!.state)
    }

    @Test fun interruptedIntentIsUnknownAndNeverReplayedEvenAfterClockRewind() = runBlocking<Unit> {
        prepare()
        journal.recordIntent("a", "i", proof, 10)
        assertEquals(1, journal.recoverInterrupted(5))
        assertEquals(0, journal.recoverInterrupted(6))
        val saved = journal.attempt("a")!!
        assertEquals("UNKNOWN", saved.state)
        assertEquals("INDETERMINATE", saved.outcome)
        assertEquals(10L, saved.finishedAt)
        assertFalse(journal.recordOutcome("a", SourceRemovalOutcome.REMOVED_VERIFIED, 11))
        assertTrue(runCatching { journal.recordIntent("b", "i", proof, 12) }.isFailure)
        assertNotNull(db.mediaDao().find("i"))
        assertEquals("SOURCE_RETAINED", imports.item("i")!!.state)
    }

    @Test fun liveVerifiedMoveOutcomeAtomicallyCompletesExactlyOneItem() = runBlocking<Unit> {
        prepare()
        journal.recordIntent("a", "i", proof, 10)
        val before = db.mediaDao().find("i")
        assertTrue(journal.finishMoveAttempt("a", SourceRemovalOutcome.REMOVED_VERIFIED, 5))
        assertEquals("REMOVED", journal.attempt("a")!!.state)
        assertEquals("COMPLETED", imports.item("i")!!.state)
        assertNull(imports.item("i")!!.errorCode)
        assertEquals(before, db.mediaDao().find("i"))
        assertFalse(journal.finishMoveAttempt("a", SourceRemovalOutcome.REMOVED_VERIFIED, 11))
    }

    @Test fun deniedMoveResultNeverCompletesQueue() = runBlocking<Unit> {
        prepare()
        journal.recordIntent("a", "i", proof, 3)
        assertTrue(journal.finishMoveAttempt("a", SourceRemovalOutcome.USER_DENIED, 4))
        assertEquals("SOURCE_RETAINED", imports.item("i")!!.state)
        assertFalse(journal.finishMoveAttempt("a", SourceRemovalOutcome.REMOVED_VERIFIED, 5))
        assertNotNull(db.mediaDao().find("i"))
    }

    @Test fun changedCatalogRollsBackOutcomeAndKeepsDurableIntent() = runBlocking<Unit> {
        prepare()
        journal.recordIntent("a", "i", proof, 3)
        db.mediaDao().setTrashed("i", 4)
        assertTrue(runCatching {
            journal.finishMoveAttempt("a", SourceRemovalOutcome.REMOVED_VERIFIED, 5)
        }.isFailure)
        assertEquals("REQUESTED", journal.attempt("a")!!.state)
        assertEquals("SOURCE_RETAINED", imports.item("i")!!.state)
        assertEquals(1, journal.recoverInterrupted(6))
        assertEquals("UNKNOWN", journal.attempt("a")!!.state)
    }

    @Test fun recordedVerifiedRemovalDoesNotYetAdvanceQueueOrRemovePrivateRecord() = runBlocking<Unit> {
        prepare()
        journal.recordIntent("a", "i", proof, 3)
        assertFalse(journal.recordOutcome("a", SourceRemovalOutcome.REMOVED_VERIFIED, 2))
        assertTrue(journal.recordOutcome("a", SourceRemovalOutcome.REMOVED_VERIFIED, 4))
        assertEquals("REMOVED", journal.attempt("a")!!.state)
        assertEquals(0, journal.recoverInterrupted(5))
        assertNotNull(db.mediaDao().find("i"))
        assertEquals("SOURCE_RETAINED", imports.item("i")!!.state)
    }
}

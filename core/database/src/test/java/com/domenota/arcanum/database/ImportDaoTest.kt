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

    @Test fun batchAssignmentsCommitOnlyVerifiedMaterialsAndSurviveRetry() = runBlocking<Unit> {
        val relations=db.relationsDao()
        val tag=relations.createOrSelectAssignment("TAG","Imported tag"){true}
        val person=relations.createOrSelectAssignment("PERSON","Imported person"){true}
        val collection=relations.createOrSelectAssignment("COLLECTION","Imported collection"){true}
        val assignments=ImportAssignments(setOf(tag),setOf(person),collection)
        val planned=batch(mode=ImportMode.COPY).copy(assignmentTagIds=ImportAssignments.encode(assignments.tagIds),
            assignmentPersonIds=ImportAssignments.encode(assignments.personIds),assignmentCollectionId=collection)
        val items=listOf(row("one",size=9),row("two",ordinal=1,size=9))
        dao.enqueueOnce(planned,items)
        assertEquals(assignments,dao.batch("b")?.assignments())
        assertNull(db.mediaDao().find("one"))
        dao.claimNext("b");dao.markVerified("one",9,hash);dao.commitVerified("one",2);dao.finishCopy("one")
        dao.claimNext("b");dao.failBeforeCommit("two","TEST_FAILURE")
        assertNull(db.mediaDao().find("two"))
        assertTrue(db.organizationDao().tagIds("two").isEmpty())
        assertEquals(setOf(tag),db.organizationDao().tagIds("one").toSet())
        assertEquals(listOf(person),relations.materialPeople("one").map{it.id})
        assertEquals(listOf(collection),relations.memberships("one").map{it.collectionId})
        dao.enqueueOnce(planned,items)
        assertTrue(runCatching{dao.enqueueOnce(planned.copy(assignmentTagIds=null),items)}.isFailure)
        assertTrue(dao.retrySelectedFailure("b","two"))
        dao.claimNext("b");dao.markVerified("two",9,hash);dao.commitVerified("two",3)
        assertEquals(setOf(tag),db.organizationDao().tagIds("two").toSet())
        assertEquals(listOf(person),relations.materialPeople("two").map{it.id})
        assertEquals(listOf(collection),relations.memberships("two").map{it.collectionId})
    }

    @Test fun removedAssignmentTargetPreventsPublicationAndMoveCheckpoint() = runBlocking<Unit> {
        val tag=db.relationsDao().createOrSelectAssignment("TAG","Temporary"){true}
        dao.enqueue(batch().copy(assignmentTagIds=ImportAssignments.encode(setOf(tag))),listOf(row(size=9)))
        db.relationsDao().deleteDirectory("TAG",tag){true}
        dao.claimNext("b");dao.markVerified("i",9,hash)
        assertTrue(runCatching{dao.commitVerified("i",2)}.isFailure)
        assertNull(db.mediaDao().find("i"))
        assertEquals("VERIFIED",dao.item("i")?.state)
        assertNull(dao.nextMoveConfirmation("b"))
    }

    @Test fun assignmentEncodingRetainsOpaqueIdsAndRejectsBrokenValues() {
        val ids=setOf("a:b","тег-2","123:abc")
        assertEquals(ids,ImportAssignments.decode(ImportAssignments.encode(ids)))
        assertEquals(emptySet<String>(),ImportAssignments.decode(null))
        assertTrue(runCatching{ImportAssignments.decode("5:abc")}.isFailure)
    }

    @Test fun directSeasonImportUsesCommittedOrdinalAndPreservesConcurrentOccupant() = runBlocking<Unit> {
        val relations=db.relationsDao()
        relations.saveCollection(CollectionEntity("series","Series",kind="SERIES")){true}
        val planned=batch(mode=ImportMode.COPY).copy(seriesId="series",season=2,firstEpisode=5)
        dao.enqueue(planned,listOf(row("one",size=9),row("two",ordinal=1,size=9)))
        dao.claimNext("b");dao.markVerified("one",9,hash);dao.commitVerified("one",2);dao.finishCopy("one")
        val link=relations.memberships("one").single()
        assertEquals(2,link.season);assertEquals(5,link.episode)
        db.mediaDao().insert(MediaEntity("other","VIDEO","other.bin","Other","other.mp4","video/mp4",9,3,sha256=hash))
        relations.applyEpisodeNumbering("series",listOf("other"),2,6,"",2,false){true}
        dao.claimNext("b");dao.markVerified("two",9,hash);dao.commitVerified("two",4);dao.finishCopy("two")
        assertNotNull(db.mediaDao().find("two"))
        assertTrue(relations.memberships("two").isEmpty())
        assertEquals("EPISODE_CONFLICT",dao.item("two")?.seriesIssue)
        assertEquals(6,relations.memberships("other").single().episode)
    }

    @Test fun cancelQueuedAndVerifiedDuplicateSkipNeverReportMoveSuccess() = runBlocking<Unit> {
        dao.enqueue(batch(),listOf(row("duplicate",size=9),row("queued",ordinal=1,size=9)))
        dao.claimNext("b");dao.markVerified("duplicate",9,hash)
        dao.markDuplicatePending("duplicate","DUPLICATE_ACTIVE")
        assertEquals(1,dao.beginDuplicateSkip("duplicate"))
        assertNull(dao.claimNext("b"))
        assertEquals(1,dao.finishDuplicateSkip("duplicate"))
        assertEquals("SKIPPED",dao.item("duplicate")?.state)
        assertEquals("DUPLICATE_SKIPPED_ACTIVE",dao.item("duplicate")?.errorCode)
        assertEquals(0,dao.cancelQueued("b"))
        dao.pauseBatch("b")
        assertEquals(1,dao.cancelQueued("b"))
        assertEquals("BATCH_CANCELLED",dao.item("queued")?.errorCode)
        assertEquals("SKIPPED",dao.item("queued")?.state)
        assertEquals(0,dao.finishCopy("duplicate"))
    }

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

    @Test fun batchCopyContinuesWithoutClaimingSourceRemovalSuccess() = runBlocking<Unit> {
        dao.enqueue(batch(),listOf(
            row("one",size=9).copy(sourceUri="content://media/external/video/media/1"),
            row("two",ordinal=1,size=9).copy(sourceUri="content://media/external/video/media/2"),
            row("three",ordinal=2,size=9)))
        assertEquals("one",dao.claimNext("b",batchCopy=true)?.id)
        dao.markVerified("one",9,hash);dao.commitVerified("one",2);dao.retainMoveSource("one","SOURCE_DELETE_NOT_ENABLED")
        assertNull(dao.claimNext("b"))
        assertEquals("two",dao.claimNext("b",batchCopy=true)?.id)
        dao.markVerified("two",9,hash);dao.markDuplicatePending("two","DUPLICATE_ACTIVE")
        assertEquals("three",dao.claimNext("b",batchCopy=true)?.id)
        assertEquals(listOf("one"),dao.mediaMoveCandidates("b",500).map{it.id})
        assertEquals("SOURCE_RETAINED",dao.item("one")?.state)
        assertEquals("DUPLICATE_PENDING",dao.item("two")?.state)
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

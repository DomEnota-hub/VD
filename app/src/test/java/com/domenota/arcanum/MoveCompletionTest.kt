package com.domenota.arcanum

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.domenota.arcanum.database.CatalogDatabase
import com.domenota.arcanum.database.ImportBatchEntity
import com.domenota.arcanum.database.ImportItemEntity
import com.domenota.arcanum.database.SourceRemovalRoute
import com.domenota.arcanum.storage.PrivateFileStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Actual Room and private bytes, synthetic source reader/result. Not Android provider QA. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26,35])
class MoveCompletionTest {
    private lateinit var db: CatalogDatabase
    private lateinit var store: PrivateFileStore
    private lateinit var original: File
    private lateinit var privateFile: File
    private lateinit var sha: String
    private var allowed = true
    private var changed = false
    private val uri = "content://media/external_primary/video/media/123"
    private val bytes = ByteArray(3007) { (it % 251).toByte() }
    private var readCount = 0
    private var hashOverride: String? = null
    private val reader = object : MoveSourceReader {
        override val route = SourceRemovalRoute.MEDIASTORE
        override suspend fun revision(uri: String): MoveSourceRevision {
            readCount++
            return MoveSourceRevision(if (changed && readCount > 1) "different" else "media:fixture:1",
                bytes.size.toLong(), "video/mp4")
        }
        override suspend fun hash(uri: String, expectedSize: Long, checkAccess: () -> Unit): String {
            checkAccess()
            return hashOverride ?: sha
        }
    }

    @Before fun init() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        File(context.filesDir, "private-media").deleteRecursively()
        store = PrivateFileStore(context)
        original = File(context.cacheDir, "move-fixture.mp4").apply { writeBytes(bytes) }
        val saved = store.importFile("i", original)
        sha = saved.sha256
        privateFile = store.file(saved.uri)
        db = Room.inMemoryDatabaseBuilder(context, CatalogDatabase::class.java).build()
        val dao = db.importDao()
        dao.enqueue(ImportBatchEntity("b", "MOVE", 1), listOf(
            ImportItemEntity("i","b",0,uri,"fixture.mp4","video/mp4","VIDEO",bytes.size.toLong()),
            ImportItemEntity("next","b",1,"content://media/external_primary/video/media/124",
                "next.mp4","video/mp4","VIDEO",bytes.size.toLong())))
        dao.claimNext("b")
        dao.markVerified("i", saved.sizeBytes, sha)
        dao.commitVerified("i", 2)
        dao.retainMoveSource("i", "SOURCE_DELETE_NOT_ENABLED")
    }
    @After fun close() { db.close() }
    private fun completion() = MoveCompletion(db, store, authorized = { allowed })

    @Test
    @Config(sdk = [26])
    fun mediaStoreRevisionRejectsUnsupportedAndroidBeforeProviderAccess() = runBlocking<Unit> {
        val source = AndroidMoveSources(ApplicationProvider.getApplicationContext<Context>(),
            SourceRemovalRoute.MEDIASTORE)
        val failure = runCatching { source.revision(uri) }.exceptionOrNull()
        assertTrue(failure is java.io.IOException)
        assertEquals("SOURCE_REMOVAL_API_UNSUPPORTED", failure?.message)
        assertNull(db.sourceRemovalDao().forItem("i"))
        assertTrue(original.exists())
    }

    @Test fun matchingProofBeforeSimulatedOsSuccessUnblocksNextFileWithoutRecopying() = runBlocking<Unit> {
        val c = completion()
        val pending = c.prepare("i", reader)
        assertEquals("REQUESTED", db.sourceRemovalDao().attempt(pending.attemptId)!!.state)
        assertNull(db.importDao().claimNext("b"))
        // Synthetic stand-in for the OS deletion, not a test of createDeleteRequest.
        assertTrue(original.delete())
        assertTrue(c.finishMediaStoreResult(pending, Activity.RESULT_OK))
        assertEquals("COMPLETED", db.importDao().item("i")!!.state)
        assertEquals("next", db.importDao().claimNext("b")!!.id)
        assertArrayEquals(bytes, privateFile.readBytes())
        assertFalse(c.finishMediaStoreResult(pending, Activity.RESULT_OK))
    }

    @Test fun denialPreservesOriginalAndDoesNotUnblockMove() = runBlocking<Unit> {
        val c = completion()
        val pending = c.prepare("i", reader)
        assertFalse(c.finishMediaStoreResult(pending, Activity.RESULT_CANCELED))
        assertEquals("RETAINED", db.sourceRemovalDao().attempt(pending.attemptId)!!.state)
        assertEquals("SOURCE_RETAINED", db.importDao().item("i")!!.state)
        assertNull(db.importDao().claimNext("b"))
        assertTrue(original.exists())
        assertArrayEquals(bytes, privateFile.readBytes())
        assertTrue(runCatching { c.prepare("i", reader) }.isFailure)
    }

    @Test fun changedSourceOrPrivateBytesNeverCreateRemovalIntent() = runBlocking<Unit> {
        val c = completion()
        changed = true
        assertTrue(runCatching { c.prepare("i", reader) }.isFailure)
        assertNull(db.sourceRemovalDao().forItem("i"))
        changed = false
        hashOverride = "b".repeat(64)
        assertTrue(runCatching { c.prepare("i", reader) }.isFailure)
        assertNull(db.sourceRemovalDao().forItem("i"))
        hashOverride = null
        privateFile.writeBytes(ByteArray(bytes.size))
        assertTrue(runCatching { c.prepare("i", reader) }.isFailure)
        assertNull(db.sourceRemovalDao().forItem("i"))
        assertTrue(original.exists())
    }

    @Test fun interruptedOrCorruptResultNeverCompletesMove() = runBlocking<Unit> {
        val c = completion()
        val pending = c.prepare("i", reader)
        allowed = false
        assertTrue(runCatching { c.finishMediaStoreResult(pending, Activity.RESULT_OK) }
            .exceptionOrNull() is ImportAccessDenied)
        allowed = true
        privateFile.writeBytes(ByteArray(bytes.size))
        assertFalse(c.finishMediaStoreResult(pending, Activity.RESULT_OK))
        assertEquals("UNKNOWN", db.sourceRemovalDao().attempt(pending.attemptId)!!.state)
        assertEquals("SOURCE_RETAINED", db.importDao().item("i")!!.state)
        assertNull(db.importDao().claimNext("b"))
    }

    @Test fun galleryGrantIsLimitedToTheExactApprovedBatchAndConsumedOnce() = runBlocking<Unit> {
        val pending = completion().prepare("i", reader)
        val secondUri = uri.substringBeforeLast('/') + "/special-fixture-2"
        val second = pending.copy(attemptId = "second-fixture",
            item = pending.item.copy(id = "second-fixture", sourceUri = secondUri))
        val context = ApplicationProvider.getApplicationContext<Context>()
        val request = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val runtime = GalleryMoveRuntime()
        assertTrue(runtime.beginPreparation("b"))
        assertFalse(runtime.beginPreparation("other"))
        runtime.prepared("b", PreparedMediaStoreBatch(listOf(pending, second), request))
        assertNull(runtime.beginFinish("b"))
        val ready = runtime.state.value as GalleryMove.Ready
        assertTrue(runtime.requestConsent(ready))
        assertFalse(runtime.requestConsent(ready))
        assertNull(runtime.beginFinish("b"))
        runtime.deliver(Activity.RESULT_OK)
        runtime.deliver(Activity.RESULT_CANCELED)
        assertNull(runtime.beginFinish("other"))
        val consent = requireNotNull(runtime.beginFinish("b"))
        assertNull(runtime.beginFinish("b"))
        val command = Intent()
        consent.grantTo(command)
        assertEquals(uri, command.clipData!!.getItemAt(0).uri.toString())
        assertEquals(secondUri, command.clipData!!.getItemAt(1).uri.toString())
        assertEquals(2, command.clipData!!.itemCount)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION, command.flags)
        val denied = Intent()
        consent.copy(result = Activity.RESULT_CANCELED).grantTo(denied)
        assertNull(denied.clipData)
        assertEquals(0, denied.flags)
        assertTrue(original.exists())
    }

    @Test fun onlyLiveUnusedWriteRequestsCanBeReleasedForRetry() = runBlocking<Unit> {
        val service = completion()
        val requested = service.prepare("i", reader)
        val removals = db.sourceRemovalDao()
        assertEquals(1, removals.releaseUnusedWriteRequests(listOf(requested.attemptId)))
        val running = service.prepare("i", reader)
        assertEquals(1, removals.markExecuting(running.attemptId))
        assertEquals(0, removals.releaseUnusedWriteRequests(listOf(running.attemptId)))
        assertEquals(0, removals.recoverInterrupted(100, "different-batch"))
        assertEquals(1, removals.recoverInterrupted(100, "b"))
        assertEquals("UNKNOWN", removals.attempt(running.attemptId)?.state)
        assertTrue(original.exists())
    }

}

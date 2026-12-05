package com.domenota.arcanum.storage

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.channels.Channels
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class ExportCopyTest {
    private lateinit var context: Context
    private lateinit var store: PrivateFileStore
    private lateinit var saved: VerifiedFile
    private lateinit var outside: File
    private val payload = ByteArray(150_007) { (it % 251).toByte() }
    private var allowed = true

    @Before fun prepare() = runBlocking<Unit> {
        context = ApplicationProvider.getApplicationContext()
        File(context.filesDir, "private-media").deleteRecursively()
        store = PrivateFileStore(context)
        val input = File(context.cacheDir, "export-original.mp4").apply { writeBytes(payload) }
        saved = store.importFile("export", input)
        outside = File(context.cacheDir, "export-destination.mp4").apply { delete() }
    }

    /** Synthetic exclusive local-file target. Not evidence of real SAF durability. */
    private inner class Target(val space: Long? = null,
                               val afterWrite: suspend () -> Unit = {}) : ExportCopyTarget {
        var writes = 0
        var reads = 0
        override suspend fun availableBytes() = space
        override suspend fun writeNewAndSync(write: suspend (OutputStream) -> Unit) {
            writes++
            FileChannel.open(outside.toPath(), StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE).use { channel ->
                write(Channels.newOutputStream(channel))
                channel.force(true)
            }
            afterWrite()
        }
        override suspend fun openReadBack(): InputStream {
            reads++
            return outside.inputStream()
        }
    }

    private suspend fun copy(target: ExportCopyTarget, progress: suspend (Long) -> Unit = {}) =
        store.copyToNewExport("export.bin", saved.sizeBytes, saved.sha256, target, { allowed }, progress)

    @Test fun observedExportReadBackReportsActualBytes()=runBlocking<Unit> {
        val phases=mutableListOf<Pair<Long,Long>>()
        val copied=mutableListOf<Long>()
        val receipt=store.copyToNewExportObserved("export.bin",saved.sizeBytes,saved.sha256,Target(),
            isAuthorized={allowed},onVerification={done,total->phases.add(done to total)},
            onProgress={copied.add(it)})
        assertEquals(saved.sizeBytes,receipt.sizeBytes)
        assertEquals(saved.sha256,receipt.sha256)
        assertEquals(saved.sizeBytes,copied.last())
        assertEquals(0L to saved.sizeBytes,phases.first())
        assertEquals(saved.sizeBytes to saved.sizeBytes,phases.last())
        assertArrayEquals(payload,outside.readBytes())
        assertTrue(store.file(saved.uri).exists())
    }

    @Test fun independentlyVerifiedCopyPreservesOriginalBytes() = runBlocking<Unit> {
        val target = Target()
        val progress = mutableListOf<Long>()
        val result = copy(target) { progress += it }
        assertEquals(ExportCopyReceipt(saved.sizeBytes, saved.sha256), result)
        assertArrayEquals(payload, outside.readBytes())
        assertArrayEquals(payload, store.file(saved.uri).readBytes())
        assertEquals(listOf(saved.sizeBytes), progress)
        assertEquals(1, target.writes)
        assertEquals(1, target.reads)
    }

    @Test fun existingDestinationCannotBeOverwritten() = runBlocking<Unit> {
        outside.writeText("pre-existing")
        val target = Target()
        assertTrue(runCatching { copy(target) }.isFailure)
        assertEquals("pre-existing", outside.readText())
        assertArrayEquals(payload, store.file(saved.uri).readBytes())
        assertEquals(0, target.reads)
    }

    @Test fun corruptedSourceFailsBeforeDestinationWrite() = runBlocking<Unit> {
        store.file(saved.uri).writeBytes(ByteArray(payload.size))
        val target = Target()
        assertTrue(runCatching { copy(target) }.exceptionOrNull() is IOException)
        assertEquals(0, target.writes)
        assertFalse(outside.exists())
        assertTrue(store.file(saved.uri).exists())
    }

    @Test fun lowSpaceFailsBeforeCreatingTarget() = runBlocking<Unit> {
        val target = Target(saved.sizeBytes - 1L)
        val failure = runCatching { copy(target) }.exceptionOrNull()
        assertTrue(failure is InsufficientStorageException)
        assertEquals(0, target.writes)
        assertFalse(outside.exists())
        assertArrayEquals(payload, store.file(saved.uri).readBytes())
    }

    @Test fun corruptDestinationNeverProducesVerifiedReceipt() = runBlocking<Unit> {
        val target = Target(afterWrite = { outside.writeBytes(ByteArray(payload.size)) })
        assertTrue(runCatching { copy(target) }.exceptionOrNull() is IOException)
        assertEquals(1, target.reads)
        assertArrayEquals(payload, store.file(saved.uri).readBytes())
        assertTrue(outside.exists()) // Unknown destination bytes are not silently erased.
    }

    @Test fun revokedAuthorizationBeforeOrDuringCopyKeepsOriginal() = runBlocking<Unit> {
        val target = Target()
        allowed = false
        assertTrue(runCatching { copy(target) }.exceptionOrNull() is CancellationException)
        assertEquals(0, target.writes)
        allowed = true
        assertTrue(runCatching { copy(target) { allowed = false } }.exceptionOrNull() is CancellationException)
        assertEquals(0, target.reads)
        assertArrayEquals(payload, store.file(saved.uri).readBytes())
    }

    @Test fun changedSourceAfterPreverificationIsRejected() = runBlocking<Unit> {
        val local = Target()
        val target = object : ExportCopyTarget {
            override suspend fun availableBytes(): Long? {
                store.file(saved.uri).writeBytes(ByteArray(payload.size))
                return null
            }
            override suspend fun writeNewAndSync(write: suspend (OutputStream) -> Unit) =
                local.writeNewAndSync(write)
            override suspend fun openReadBack() = local.openReadBack()
        }
        assertTrue(runCatching { copy(target) }.exceptionOrNull() is IOException)
        assertEquals(0, local.reads)
        assertTrue(store.file(saved.uri).exists())
    }
}

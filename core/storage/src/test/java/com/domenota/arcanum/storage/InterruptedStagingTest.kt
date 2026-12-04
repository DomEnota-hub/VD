package com.domenota.arcanum.storage

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.nio.file.Files

/** Seeded interrupted filesystem states, not a killed Android process or power-cut test. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class InterruptedStagingTest {
    private lateinit var context: Context
    private val bytes = "0123456789".toByteArray()
    private lateinit var original: File
    private val root get() = File(context.filesDir, "private-media")
    private fun stage(content: ByteArray) = File(root.apply { mkdirs() }, ".import-record.bin.tmp").apply { writeBytes(content) }
    @Before fun prepare() {
        context = ApplicationProvider.getApplicationContext()
        root.deleteRecursively()
        original = File(context.cacheDir, "source.bin").apply { writeBytes(bytes) }
    }
    private fun onlyPublished(saved: VerifiedFile) {
        assertArrayEquals(original.readBytes(), PrivateFileStore(context).file(saved.uri).readBytes())
        assertEquals(listOf("record.bin"), root.list()!!.toList())
    }

    @Test fun partialCopyResumesWithSpaceOnlyForRemainingBytes() = runBlocking {
        stage(bytes.copyOf(6))
        val progress = mutableListOf<Long>()
        val saved = PrivateFileStore(context, freeBytes = { 32L * 1024 * 1024 + 4 })
            .importUri("record", Uri.fromFile(original).toString(), original.length()) { progress += it }
        onlyPublished(saved)
        assertEquals(6L, progress.first())
        assertEquals(10L, progress.last())
    }

    @Test fun completeUnpublishedCopyCanFinishWithoutSpaceForAnotherCopy() = runBlocking {
        stage(bytes)
        val saved = PrivateFileStore(context, freeBytes = { 0 }).importFile("record", original)
        onlyPublished(saved)
    }

    @Test fun changedSourcePrefixPreservesBothInputsAndDoesNotPublish() = runBlocking {
        val previous = stage("old-prefix".toByteArray())
        val failure = runCatching { PrivateFileStore(context).importFile("record", original) }.exceptionOrNull()
        assertTrue(failure is IOException)
        assertEquals("old-prefix", previous.readText())
        assertArrayEquals(bytes, original.readBytes())
        assertFalse(File(root, "record.bin").exists())
        assertEquals(1, root.list()!!.size)
    }

    @Test fun stagedBytesLongerThanSelectedSourceAreNotTruncatedOrPublished() = runBlocking {
        val previous = stage("0123456789-preserve".toByteArray())
        assertTrue(runCatching { PrivateFileStore(context).importFile("record", original) }.exceptionOrNull() is IOException)
        assertEquals("0123456789-preserve", previous.readText())
        assertArrayEquals(bytes, original.readBytes())
        assertFalse(File(root, "record.bin").exists())
    }

    @Test fun stagedSymlinkCannotRedirectAnAppendOutsidePrivateStorage() = runBlocking {
        root.mkdirs()
        val outside = File(context.cacheDir, "foreign.bin").apply { writeText("untouched") }
        val link = File(root, ".import-record.bin.tmp")
        Files.createSymbolicLink(link.toPath(), outside.toPath())
        assertTrue(runCatching { PrivateFileStore(context).importFile("record", original) }.exceptionOrNull() is IOException)
        assertEquals("untouched", outside.readText())
        assertTrue(Files.isSymbolicLink(link.toPath()))
        assertFalse(File(root, "record.bin").exists())
    }

    @Test fun unavailableSourceKeepsPriorCopyAndLaterRetryReusesIt() = runBlocking {
        val previous = stage(bytes.copyOf(6))
        val uri = Uri.fromFile(original).toString()
        original.delete()
        assertTrue(runCatching { PrivateFileStore(context).importUri("record", uri, 10) }.exceptionOrNull() is IOException)
        assertArrayEquals(bytes.copyOf(6), previous.readBytes())
        original.writeBytes(bytes)
        onlyPublished(PrivateFileStore(context).importUri("record", uri, 10))
    }

    @Test fun cancelDuringResumeDoesNotErasePreexistingBytes() = runBlocking {
        val previous = stage(bytes.copyOf(6))
        var reported = -1L
        val failure = runCatching {
            PrivateFileStore(context).importUri("record", Uri.fromFile(original).toString(), 10) {
                reported = it
                throw CancellationException("Synthetic cancellation")
            }
        }.exceptionOrNull()
        assertTrue(failure is CancellationException)
        assertEquals(6L, reported)
        assertArrayEquals(bytes.copyOf(6), previous.readBytes())
        onlyPublished(PrivateFileStore(context).importFile("record", original))
    }

    @Test fun prefixAcrossSeveralBuffersAndCanonicalIdAliasReuseOneCopy() = runBlocking {
        original.writeBytes(ByteArray(25_017) { (it % 251).toByte() })
        stage(original.readBytes().copyOf(16_013))
        onlyPublished(PrivateFileStore(context).importFile("record.bin", original))
    }

    @Test fun simultaneousIdenticalRetriesPublishOneOriginalWithoutSharedStagingRaces() = runBlocking {
        original.writeBytes(ByteArray(2_000_001) { (it % 251).toByte() })
        val first = async(Dispatchers.IO) { PrivateFileStore(context).importFile("record", original) }
        val second = async(Dispatchers.IO) { PrivateFileStore(context).importFile("record.bin", original) }
        val saved = first.await()
        assertEquals(saved, second.await())
        onlyPublished(saved)
    }
}

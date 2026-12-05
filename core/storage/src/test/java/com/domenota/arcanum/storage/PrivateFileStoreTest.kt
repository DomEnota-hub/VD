package com.domenota.arcanum.storage

import android.content.Context
import android.net.Uri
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
import java.nio.file.Files

/** Adapted from ML PrivateFileStoreTest, commit 7f72377bd6c7be8d2264d8825a19350246047de5. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class PrivateFileStoreTest {
    private lateinit var context: Context
    private lateinit var store: PrivateFileStore

    @Before fun setup() {
        context = ApplicationProvider.getApplicationContext()
        File(context.filesDir, "private-media").deleteRecursively()
        store = PrivateFileStore(context)
    }
    private fun source(name: String = "source.mp4", bytes: ByteArray = "original".toByteArray()) =
        File(context.cacheDir, name).apply { writeBytes(bytes) }

    @Test fun verifiedImportPreservesSourceAndOriginalBytes() = runBlocking<Unit> {
        val original = source(bytes = ByteArray(200_123) { (it % 251).toByte() })
        val saved = store.importUri("record-1.mp4", Uri.fromFile(original).toString(), original.length())
        assertTrue(store.owns(saved.uri))
        assertEquals("record-1.mp4", store.file(saved.uri).name)
        assertArrayEquals(original.readBytes(), store.file(saved.uri).readBytes())
        assertTrue(original.exists())
        assertEquals(200_123L, saved.sizeBytes)
        assertEquals("b29153d22f8399f5cb0a462c0571ea860b344e08d8a517cbc9a98531b1e711b8", saved.sha256)
        assertEquals(listOf("record-1.mp4"), store.file(saved.uri).parentFile!!.list()!!.toList())
    }
    @Test fun readBackReportsVerifiedBytesWithoutWeakeningIntegrity() = runBlocking<Unit> {
        val original=source(bytes=ByteArray(2_100_000){(it%251).toByte()})
        val verification=mutableListOf<Pair<Long,Long>>()
        val saved=store.importUriObserved("observed",Uri.fromFile(original).toString(),original.length(),{},
            {done,total->verification.add(done to total)})
        assertEquals(0L to original.length(),verification.first())
        assertEquals(original.length() to original.length(),verification.last())
        assertTrue(verification.zipWithNext().all{(a,b)->a.first<=b.first && a.second==b.second})
        assertArrayEquals(original.readBytes(),store.file(saved.uri).readBytes())
        assertTrue(original.exists())
    }

    @Test fun retryReusesIdenticalDestinationWithoutAnotherCopy() = runBlocking<Unit> {
        val original = source(bytes = "keep these bytes".toByteArray())
        val first = store.importFile("record", original)
        val noCopySpace = PrivateFileStore(context, freeBytes = { 0L })
        val second = noCopySpace.importFile("record", original)
        assertEquals("record.bin", store.file(first.uri).name)
        assertEquals(first, second)
        assertTrue(original.exists())
    }
    @Test fun differentBytesNeverOverwriteCommittedDestination() = runBlocking<Unit> {
        val original = source()
        val saved = store.importFile("record.mp4", original)
        original.writeText("replacement")
        try { store.importFile("record.mp4", original); fail("Conflict must fail") }
        catch (_: IOException) {
            assertEquals("original", store.file(saved.uri).readText())
            assertEquals("replacement", original.readText())
        }
    }
    @Test fun rejectsTraversalSiblingPrefixesAndForeignSchemes() = runBlocking<Unit> {
        val original = source()
        for (id in listOf("../escape.mp4", "/absolute.mp4", "a/b", "..", "a..mp4")) {
            try { store.importFile(id, original); fail("Unsafe ID accepted") }
            catch (_: IllegalArgumentException) { }
        }
        val saved = store.importFile("safe.mp4", original)
        val root = store.file(saved.uri).parentFile!!
        assertFalse(store.owns(Uri.fromFile(File(root.path + "-other", "safe.mp4")).toString()))
        assertFalse(store.owns("content://foreign/safe.mp4"))
        assertFalse(store.owns(Uri.fromFile(root).toString()))
        assertFalse(store.owns("file://${root.path}/../private-media/safe.mp4"))
        assertThrows(IllegalArgumentException::class.java) { store.file("file:///etc/passwd") }
    }
    @Test fun refusesSymlinkOutsidePrivateDirectory() = runBlocking<Unit> {
        val original = source()
        val root = store.file(store.importFile("safe.mp4", original).uri).parentFile!!
        val link = File(root, "escape.mp4")
        Files.createSymbolicLink(link.toPath(), original.toPath())
        assertFalse(store.owns(Uri.fromFile(link).toString()))
        assertThrows(IllegalArgumentException::class.java) { store.file(Uri.fromFile(link).toString()) }
    }
    @Test fun missingSourceDoesNotDamageCommittedFilesOrLeaveTemporaryData() = runBlocking<Unit> {
        val original = source()
        val saved = store.importFile("safe.mp4", original)
        val missing = File(context.cacheDir, "missing.mp4").apply { delete() }
        try { store.importUri("new.mp4", Uri.fromFile(missing).toString()); fail("Missing source must fail") }
        catch (_: IOException) {
            assertEquals("original", store.file(saved.uri).readText())
            assertEquals(listOf("safe.mp4"), store.file(saved.uri).parentFile!!.list()!!.toList())
        }
    }
    @Test fun sourceSizeMismatchDoesNotPublishOrDeleteOriginal() = runBlocking<Unit> {
        val original = source()
        try { store.importUri("safe.mp4", Uri.fromFile(original).toString(), 100L); fail("Size mismatch must fail") }
        catch (_: IOException) {
            assertEquals("original", original.readText())
            assertTrue(File(context.filesDir, "private-media").listFiles().orEmpty().isEmpty())
        }
    }
    @Test fun lackOfSpaceStopsBeforePublicationAndPreservesSource() = runBlocking<Unit> {
        val original = source()
        val full = PrivateFileStore(context, freeBytes = { 1L })
        try { full.importFile("safe.mp4", original); fail("No space must fail") }
        catch (_: InsufficientStorageException) {
            assertEquals("original", original.readText())
            assertTrue(File(context.filesDir, "private-media").listFiles().orEmpty().isEmpty())
        }
    }
    @Test fun cancellationRemovesStagingFileAndPreservesOnlySource() = runBlocking<Unit> {
        val original = source(bytes = ByteArray(2_000_000) { 7 })
        try {
            store.importUri("safe.mp4", Uri.fromFile(original).toString(), original.length()) {
                if (it > 0) throw CancellationException("User paused")
            }
            fail("Cancellation must propagate")
        } catch (_: CancellationException) {
            assertEquals(2_000_000L, original.length())
            assertTrue(File(context.filesDir, "private-media").listFiles().orEmpty().isEmpty())
        }
    }
    @Test fun corruptedStagingBytesFailIntegrityVerification() = runBlocking<Unit> {
        val original = source(bytes = ByteArray(20_000) { 7 })
        try {
            store.importUri("safe.mp4", Uri.fromFile(original).toString(), original.length()) { copied ->
                if (copied == original.length()) {
                    File(context.filesDir, "private-media").listFiles()!!.single { it.name.startsWith(".import-") }
                        .writeBytes(ByteArray(20_000) { 8 })
                }
            }
            fail("Different staged bytes must fail verification")
        } catch (_: IOException) {
            assertArrayEquals(ByteArray(20_000) { 7 }, original.readBytes())
            assertTrue(File(context.filesDir, "private-media").listFiles().orEmpty().isEmpty())
        }
    }
    @Test fun privateRemovalIsIdempotentAndDoesNotRemoveSource() = runBlocking<Unit> {
        val original = source()
        val saved = store.importFile("safe.mp4", original)
        assertTrue(store.remove(saved.uri))
        assertTrue(store.remove(saved.uri))
        assertTrue(original.exists())
        assertFalse(store.file(saved.uri).exists())
    }
}

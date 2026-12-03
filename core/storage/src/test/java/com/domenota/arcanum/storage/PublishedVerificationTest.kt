package com.domenota.arcanum.storage

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/** Real owned-file verification; coordinator fake boundaries do not cover these paths. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class PublishedVerificationTest {
    private lateinit var context: Context
    private lateinit var store: PrivateFileStore
    private lateinit var source: File
    private val abcSha = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

    @Before fun prepare() {
        context = ApplicationProvider.getApplicationContext()
        File(context.filesDir, "private-media").deleteRecursively()
        store = PrivateFileStore(context)
        source = File(context.cacheDir, "verification-fixture").apply { writeText("abc") }
    }

    @Test fun unchangedBytesVerifyAndSameSizeCorruptionFails() = runBlocking {
        val saved = store.importFile("owned", source)
        assertEquals(abcSha, saved.sha256)
        assertTrue(store.verifyPublished("owned", 3L, abcSha))
        store.file(saved.uri).writeText("abd")
        assertFalse(store.verifyPublished("owned", 3L, abcSha))
        assertEquals("abc", source.readText())
    }

    @Test fun truncatedOrMissingPrivateFileCannotVerify() = runBlocking {
        val saved = store.importFile("owned", source)
        store.file(saved.uri).writeText("a")
        assertFalse(store.verifyPublished("owned", 3L, abcSha))
        assertTrue(store.file(saved.uri).delete())
        assertFalse(store.verifyPublished("owned", 3L, abcSha))
        assertEquals("abc", source.readText())
    }

    @Test fun legacyStorageNameIsVerifiedButUntrustedNamesAreRejected() = runBlocking {
        store.importFile("legacy.jpg", source)
        assertTrue(store.verifyStorageName("legacy.jpg", 3L, abcSha))
        for (name in listOf("../verification-fixture", "sub/file.bin", "file:///tmp/private.bin")) {
            assertTrue(runCatching { store.verifyStorageName(name, 3L, abcSha) }.exceptionOrNull() is IllegalArgumentException)
        }
        assertTrue(runCatching { store.verifyPublished("legacy.jpg", 3L, abcSha) }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { store.verifyPublished("owned", -1L, abcSha) }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { store.verifyPublished("owned", 3L, "not-a-sha256") }.exceptionOrNull() is IllegalArgumentException)
        assertEquals("abc", source.readText())
    }

    @Test fun symlinkCannotMakeOutsideBytesLookLikeOwnedMedia() = runBlocking {
        // Only a test-owned symlink and fixture. No user files are accessed.
        store.importFile("valid", source) // create the private root using production code
        val link = File(context.filesDir, "private-media/linked.bin")
        Files.createSymbolicLink(link.toPath(), source.toPath())
        assertTrue(runCatching { store.verifyPublished("linked", 3L, abcSha) }.exceptionOrNull() is IllegalArgumentException)
        assertEquals("abc", source.readText())
    }
}

package com.domenota.arcanum.storage

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission

/** Real filesystem permission faults; not a simulated device power cut. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class PrivateDirectoryDurabilityTest {
    private lateinit var context: Context
    private lateinit var store: PrivateFileStore
    private lateinit var source: File

    @Before fun prepare() {
        context = ApplicationProvider.getApplicationContext()
        File(context.filesDir, "private-media").deleteRecursively()
        store = PrivateFileStore(context)
        source = File(context.cacheDir, "directory-sync-fixture").apply { writeText("abc") }
    }

    private suspend fun refusesPublicationWhenParentCannotBeOpened(parent: File) {
        val permissions = Files.getPosixFilePermissions(parent.toPath())
        try {
            // Keep traversal/write rights: copying and fsync of the child itself
            // can succeed, but opening this parent directory for fsync must fail.
            Files.setPosixFilePermissions(parent.toPath(), permissions - setOf(
                PosixFilePermission.OWNER_READ, PosixFilePermission.GROUP_READ,
                PosixFilePermission.OTHERS_READ))
            assumeFalse("Root/privileged test user cannot exercise this fault", parent.canRead())
            val failure = runCatching { store.importFile("parent-sync", source) }.exceptionOrNull()
            assertTrue("No verified copy before all owned directory entries can be synced", failure is IOException)
            assertFalse(File(context.filesDir, "private-media/parent-sync.bin").exists())
            assertEquals("abc", source.readText())
        } finally {
            Files.setPosixFilePermissions(parent.toPath(), permissions)
        }
        // Recovery must sync again even when mkdir succeeded before the failed sync.
        val saved = store.importFile("parent-sync", source)
        assertEquals(3L, saved.sizeBytes)
        assertEquals("abc", source.readText())
    }

    @Test fun newPrivateRootNeedsItsParentDirectorySynced() = runBlocking {
        refusesPublicationWhenParentCannotBeOpened(context.filesDir)
    }

    @Test fun existingRootIsNotAssumedDurableOnFirstUse() = runBlocking {
        assertTrue(File(context.filesDir, "private-media").mkdirs())
        refusesPublicationWhenParentCannotBeOpened(context.filesDir)
    }

    @Test fun platformFilesDirectoryEntryAlsoNeedsItsOwnedParentSynced() = runBlocking {
        refusesPublicationWhenParentCannotBeOpened(context.filesDir.canonicalFile.parentFile!!)
    }
}

package com.domenota.arcanum.storage

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[26,35])
class PdfReplacementJournalTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private fun identity(value: ByteArray) = PdfFileIdentity(value.size.toLong(),
        MessageDigest.getInstance("SHA-256").digest(value).joinToString("") { "%02x".format(it.toInt() and 255) })
    private suspend fun scenario(commit: Boolean, install: Boolean) {
        val store = PrivateFileStore(context)
        val id = "pdf-rewrite-test"
        val old = "original page objects".toByteArray()
        val next = "new page objects".toByteArray()
        val source = File(context.cacheDir,"rewrite-test-original")
        val stage = File(context.noBackupFilesDir,"pdf-edit-stage/edit-test")
        stage.mkdirs()
        val candidate = File(stage,"candidate.pdf")
        source.writeBytes(old); candidate.writeBytes(next)
        val original = store.importFile(id,source)
        val journal = PdfReplacementJournal(context)
        val record = PdfReplacementRecord(id,identity(old),identity(next))
        try {
            journal.prepare(record,candidate) {}
            assertTrue(runCatching { store.fileByStorageName("$id.bin") }.isFailure)
            if (install) journal.install(record) {}
            journal.recover { if (commit) record.candidate else record.previous }
            val expected = if(commit)next else old
            assertArrayEquals(expected,store.fileByStorageName("$id.bin").readBytes())
            journal.recover { if(commit)record.candidate else record.previous }
            assertArrayEquals(expected,store.fileByStorageName("$id.bin").readBytes())
        } finally {
            // Test cleanup only, never application recovery.
            File(context.filesDir,"private-media/.pdf-rewrite").deleteRecursively()
            store.remove(original.uri)
            stage.deleteRecursively(); source.delete()
        }
    }
    @Test fun newCopyRollsBackOnlyItsOwnUncommittedBytes()=runBlocking{
        val store=PrivateFileStore(context)
        val source=File(context.cacheDir,"rewrite-copy-source").apply{writeText("original")}
        store.importFile("source-original",source)
        val stage=File(context.noBackupFilesDir,"pdf-edit-stage/edit-copy").apply{mkdirs()}
        val bytes="extracted pages".toByteArray()
        val candidate=File(stage,"candidate.pdf").apply{writeBytes(bytes)}
        val journal=PdfReplacementJournal(context)
        val record=PdfReplacementRecord("new-copy",null,identity(bytes))
        try{
            journal.prepare(record,candidate){}
            journal.install(record){}
            journal.recover{null}
            assertFalse(store.fileByStorageName("new-copy.bin").exists())
            assertEquals("original",store.fileByStorageName("source-original.bin").readText())
            journal.prepare(record,candidate){}
            journal.install(record){}
            journal.recover{record.candidate}
            assertArrayEquals(bytes,store.fileByStorageName("new-copy.bin").readBytes())
        }finally{
            File(context.filesDir,"private-media/.pdf-rewrite").deleteRecursively()
            store.fileByStorageName("new-copy.bin").delete();store.fileByStorageName("source-original.bin").delete()
            stage.deleteRecursively();source.delete()
        }
    }
    @Test fun interruptedBeforeSwapKeepsOriginal()=runBlocking { scenario(commit=false,install=false) }
    @Test fun interruptedAfterSwapRollsBackWhenDatabaseIsOld()=runBlocking { scenario(commit=false,install=true) }
    @Test fun committedDatabaseKeepsNewBytes()=runBlocking { scenario(commit=true,install=true) }
}

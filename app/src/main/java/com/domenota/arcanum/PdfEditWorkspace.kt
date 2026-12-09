package com.domenota.arcanum

import android.content.Context
import com.domenota.arcanum.database.CatalogDatabase
import com.domenota.arcanum.database.MediaEntity
import com.domenota.arcanum.database.requireCatalogAccess
import com.domenota.arcanum.pdf.PdfEngine
import com.domenota.arcanum.storage.ExportCopyTarget
import com.domenota.arcanum.storage.PrivateFileStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardOpenOption
import java.security.MessageDigest

/** A future vetted object writer receives verified disposable snapshots only.
 * It must refuse unsupported features, including encryption, digital signatures,
 * forms, actions and document/page structures it cannot preserve. Never rasterize. */
internal fun interface PdfPageObjectWriter {
    suspend fun write(plan: PdfPhysicalEditPlan, snapshots: Map<String, File>,
        output: File, checkAccess: () -> Unit)
}

internal data class PdfStagedReceipt(val sizeBytes: Long, val sha256: String, val pageCount: Int)

/** Staging/independent readback only. No replacement, Room mutation, UI entry
 * or release permission. Crash remnants contain only copies in noBackupFilesDir.
 * They are not recovery backups for a replaced file. */
internal class PdfEditWorkspace(context: Context, private val catalog: CatalogDatabase,
    private val authorized: () -> Boolean) {
    private val app = context.applicationContext
    private val store = PrivateFileStore(app)

    suspend fun verifyCandidate(plan: PdfPhysicalEditPlan, writer: PdfPageObjectWriter): PdfStagedReceipt =
        withVerifiedCandidate(plan,writer) { _,receipt -> receipt }

    /** Candidate remains private and alive only for the duration of consume. */
    suspend fun <T> withVerifiedCandidate(plan: PdfPhysicalEditPlan, writer: PdfPageObjectWriter,
        consume: suspend (File,PdfStagedReceipt)->T): T =
        withContext(Dispatchers.IO) {
            gate.withLock {
                val job = currentCoroutineContext()
                fun access() { job.ensureActive(); requireCatalogAccess(authorized) }
                access()
                val records = plan.sources().associate { source ->
                    val row = requireNotNull(catalog.mediaDao().find(source.mediaId))
                    check(row.kind == "PDF" && row.trashedAt == null &&
                        row.sha256 == source.sha256 && row.pageCount == source.pageCount &&
                        row.storageName == "${row.id}.bin" && row.sizeBytes > 0) { "PDF_EDIT_SOURCE_CHANGED" }
                    row.id to row
                }
                check(records.size <= 16) { "PDF_EDIT_TOO_MANY_SOURCES" }
                val bytes = records.values.fold(0L) { total, row -> Math.addExact(total, row.sizeBytes) }
                check(bytes in 1..MAX_SOURCE_BYTES) { "PDF_EDIT_SOURCE_LIMIT" }
                val parent = app.noBackupFilesDir.canonicalFile
                val root = File(parent, "pdf-edit-stage")
                if (!root.isDirectory) root.mkdir()
                check(root.isDirectory && root.canonicalFile == root.absoluteFile &&
                    Files.isDirectory(root.toPath(), NOFOLLOW_LINKS)) { "PDF_EDIT_STAGE_PATH" }
                // The gate excludes active workspaces; recover abandoned copies
                // before reserving space. Never visit catalog-owned storage.
                cleanupPdfEditStages(root)
                check(root.usableSpace >= Math.addExact(Math.multiplyExact(bytes, 3L), RESERVE)) { "PDF_EDIT_SPACE" }
                val directory = Files.createTempDirectory(root.toPath(), "edit-").toFile()
                val snapshots = linkedMapOf<String, File>()
                val created = mutableListOf<File>()
                try {
                    for ((index, row) in records.values.withIndex()) {
                        access()
                        val file = File(directory, "source-$index.pdf")
                        created += file
                        store.copyToNewExport(row.storageName, row.sizeBytes, requireNotNull(row.sha256),
                            LocalPdfSnapshot(file), authorized)
                        check(fingerprint(file, ::access) == (row.sizeBytes to row.sha256)) { "PDF_EDIT_SNAPSHOT_CHANGED" }
                        snapshots[row.id] = file
                    }
                    val output = File(directory, "candidate.pdf")
                    check(output.createNewFile())
                    created += output
                    access()
                    writer.write(plan, snapshots.toMap(), output, ::access)
                    access()
                    check(output.length() in 1..MAX_OUTPUT_BYTES) { "PDF_EDIT_OUTPUT_LIMIT" }
                    check(regular(output))
                    // Writer may close its handle before returning; sync the exact candidate before readback.
                    FileChannel.open(output.toPath(), StandardOpenOption.WRITE).use { it.force(true) }
                    val expected = fingerprint(output, ::access)
                    val readers = linkedMapOf<String, EngineReader>()
                    try {
                        for ((id, file) in snapshots) {
                            access()
                            val row = records.getValue(id)
                            check(fingerprint(file, ::access) == (row.sizeBytes to row.sha256)) { "PDF_EDIT_SNAPSHOT_CHANGED" }
                            readers[id] = EngineReader(PdfEngine(app, file, null))
                        }
                        EngineReader(PdfEngine(app, output, null)).use { result ->
                            verifyPdfPageOutput(plan, readers, result, ::access)
                        }
                    } finally {
                        readers.values.forEach { runCatching { it.close() } }
                    }
                    for (row in records.values) {
                        access()
                        check(catalog.mediaDao().find(row.id)?.let { sameSource(it, row) } == true &&
                            store.verifyStorageName(row.storageName, row.sizeBytes, requireNotNull(row.sha256))) {
                            "PDF_EDIT_SOURCE_CHANGED"
                        }
                    }
                    access()
                    check(fingerprint(output, ::access) == expected) { "PDF_EDIT_OUTPUT_CHANGED" }
                    consume(output,PdfStagedReceipt(expected.first, expected.second, plan.pageCount))
                } finally {
                    // Only these newly owned regular staging files. Never traverse
                    // unknown entries and never touch catalog-owned originals.
                    for (file in created.asReversed()) if (regular(file)) file.delete()
                    directory.delete()
                    cleanupPdfEditStages(root)
                }
            }
        }

    private fun sameSource(a: MediaEntity, b: MediaEntity) = a.id == b.id && a.kind == "PDF" &&
        a.trashedAt == null && a.storageName == b.storageName && a.sha256 == b.sha256 &&
        a.sizeBytes == b.sizeBytes && a.pageCount == b.pageCount

    private class LocalPdfSnapshot(private val file: File) : ExportCopyTarget {
        override suspend fun availableBytes(): Long = file.parentFile?.usableSpace ?: 0
        override suspend fun writeNewAndSync(write: suspend (OutputStream) -> Unit) {
            check(file.createNewFile() && regular(file))
            FileOutputStream(file).use { output -> write(output); output.flush(); output.fd.sync() }
            FileChannel.open(requireNotNull(file.parentFile).toPath(), StandardOpenOption.READ).use { it.force(true) }
        }
        override suspend fun openReadBack(): InputStream {
            check(regular(file))
            return file.inputStream()
        }
    }

    private class EngineReader(private val engine: PdfEngine) : PdfVerificationReader, java.io.Closeable {
        override val pageCount: Int get() = engine.pageCount()
        override fun pageSize(page: Int): Pair<Int, Int> = engine.pageSize(page).let { it.width to it.height }
        override fun textLength(page: Int): Int = engine.textLength(page)
        override fun textRange(page: Int, start: Int, length: Int): String = engine.textRange(page, start, length)
        override fun visualDigest(page: Int): String {
            val bitmap = engine.render(page, 256, false)
            return try {
                val pixels = IntArray(bitmap.width * bitmap.height)
                bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                val digest = MessageDigest.getInstance("SHA-256")
                for (value in pixels) {
                    digest.update((value ushr 24).toByte()); digest.update((value ushr 16).toByte())
                    digest.update((value ushr 8).toByte()); digest.update(value.toByte())
                }
                hex(digest.digest())
            } finally { bitmap.recycle() }
        }
        override fun close() = engine.close()
    }

    private companion object {
        val gate = Mutex()
        const val MAX_SOURCE_BYTES = 512L * 1024 * 1024
        const val MAX_OUTPUT_BYTES = 1024L * 1024 * 1024
        const val RESERVE = 32L * 1024 * 1024
        fun regular(file: File): Boolean = file.canonicalFile == file.absoluteFile &&
            Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS)
        fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 255) }
        fun fingerprint(file: File, checkAccess: () -> Unit): Pair<Long, String> {
            check(regular(file))
            val digest = MessageDigest.getInstance("SHA-256")
            var count = 0L
            val buffer = ByteArray(256 * 1024)
            file.inputStream().use { input ->
                while (true) {
                    checkAccess()
                    val n = input.read(buffer)
                    if (n < 0) break
                    if (n == 0) continue
                    count = Math.addExact(count, n.toLong())
                    check(count <= MAX_OUTPUT_BYTES)
                    digest.update(buffer, 0, n)
                }
            }
            checkAccess()
            check(file.length() == count)
            return count to hex(digest.digest())
        }
    }
}

/** Cleanup is restricted to the private stage root and generated file names.
 * Called only while the workspace gate is held. Unknown files, directories and
 * symbolic links are preserved; the durable replacement journal is elsewhere. */
internal fun cleanupPdfEditStages(root:File) {
    if(root.name!="pdf-edit-stage" || !runCatching {
            root.canonicalFile==root.absoluteFile && Files.isDirectory(root.toPath(),NOFOLLOW_LINKS)
        }.getOrDefault(false))return
    val directories=root.listFiles() ?: return
    for(directory in directories){
        runCatching {
            if(!directory.name.matches(Regex("edit-[0-9]+")) ||
                directory.canonicalFile!=directory.absoluteFile ||
                !Files.isDirectory(directory.toPath(),NOFOLLOW_LINKS))return@runCatching
            val files=directory.listFiles() ?: return@runCatching
            fun owned(file:File)=
                (file.name=="candidate.pdf" || file.name.matches(Regex("source-[0-9]+\\.pdf")) ||
                    file.name.matches(Regex("PDFBox[0-9]+\\.tmp"))) &&
                file.parentFile==directory && file.canonicalFile==file.absoluteFile &&
                Files.isRegularFile(file.toPath(),NOFOLLOW_LINKS)
            if(!files.all(::owned))return@runCatching
            for(file in files){
                if(!owned(file) || !file.delete())return@runCatching
            }
            directory.delete()
        }
    }
}

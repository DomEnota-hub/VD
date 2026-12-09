package com.domenota.arcanum.storage

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption
import java.security.MessageDigest

data class PdfFileIdentity(val size: Long, val sha256: String) {
    init { require(size > 0 && sha256.matches(Regex("[a-f0-9]{64}"))) }
}

data class PdfReplacementRecord(val mediaId: String, val previous: PdfFileIdentity?, val candidate: PdfFileIdentity) {
    init {
        require(mediaId.matches(Regex("[A-Za-z0-9_-]{1,100}")))
        require(previous != candidate)
    }
}

/**
 * Single private replacement journal. The durable catalog fingerprint is the
 * commit decision: if it is old, restore old bytes; if new, keep verified new
 * bytes. A third/unknown identity blocks access and retains the journal.
 *
 * The caller must hold the application's transfer-consumer mutex and stop
 * stale readers before prepare/install. Recovery runs before catalog use.
 * No arbitrary destination, no user-supplied path, no external file mutation.
 */
class PdfReplacementJournal(context: Context) {
    private val app = context.applicationContext
    private val files = app.filesDir.canonicalFile
    private val mediaRoot = File(files, "private-media")
    private val root = File(mediaRoot, ".pdf-rewrite")
    private val manifest = File(root, "intent")
    private val temporary = File(root, "intent.tmp")
    private val backup = File(root, "original")
    private val staged = File(root, "candidate")

    fun prepare(record: PdfReplacementRecord, verifiedCandidate: File, checkAccess: () -> Unit) =
        synchronized(gate) {
            checkAccess()
            requireDirectory(mediaRoot)
            val stageRoot = File(app.noBackupFilesDir.canonicalFile, "pdf-edit-stage")
            requireDirectory(stageRoot)
            val workspace = requireNotNull(verifiedCandidate.parentFile)
            require(workspace.parentFile == stageRoot && workspace.name.startsWith("edit-") &&
                verifiedCandidate.name == "candidate.pdf")
            requireDirectory(workspace)
            requireRegular(verifiedCandidate)
            val target = target(record.mediaId)
            val previous=record.previous
            fun checkOriginal(){
                if(previous==null)check(!exists(target)){"PDF_COPY_TARGET_EXISTS"}
                else check(fingerprint(target,checkAccess)==previous){"PDF_REWRITE_SOURCE_CHANGED"}
            }
            checkOriginal()
            check(fingerprint(verifiedCandidate, checkAccess) == record.candidate) { "PDF_REWRITE_CANDIDATE_CHANGED" }
            check(!exists(root)) { "PDF_REWRITE_RECOVERY_REQUIRED" }
            val space = Math.addExact(Math.addExact(previous?.size ?: 0L, record.candidate.size), 32L * 1024 * 1024)
            check(mediaRoot.usableSpace >= space) { "PDF_REWRITE_SPACE" }
            check(root.mkdir())
            requireDirectory(root)
            sync(mediaRoot)
            // Before the manifest exists the live file has not been replaced.
            // A crash leaves only disposable, private staging copies.
            if(previous!=null)copyVerified(target, backup, previous, checkAccess)
            copyVerified(verifiedCandidate, staged, record.candidate, checkAccess)
            checkAccess()
            checkOriginal()
            val body = listOf("1", record.mediaId, (previous?.size ?: 0L).toString(), previous?.sha256 ?: "-",
                record.candidate.size.toString(), record.candidate.sha256).joinToString("\n", postfix="\n")
            check(temporary.createNewFile())
            FileOutputStream(temporary).use { it.write(body.toByteArray(Charsets.UTF_8)); it.fd.sync() }
            Files.move(temporary.toPath(), manifest.toPath(), ATOMIC_MOVE)
            sync(root)
            checkAccess()
        }

    /** Must be called inside the catalog transaction, after all metadata/source
     * preconditions have been checked. The journal was committed first. */
    fun install(record: PdfReplacementRecord, checkAccess: () -> Unit) = synchronized(gate) {
        checkAccess()
        check(read() == record) { "PDF_REWRITE_INTENT_CHANGED" }
        val target = target(record.mediaId)
        val previous=record.previous
        if(previous==null)check(!exists(target) && !exists(backup)){"PDF_COPY_TARGET_EXISTS"}
        else{
            check(fingerprint(target,checkAccess)==previous)
            check(fingerprint(backup,checkAccess)==previous)
        }
        check(fingerprint(staged, checkAccess) == record.candidate)
        checkAccess()
        if(previous==null)Files.move(staged.toPath(),target.toPath(),ATOMIC_MOVE)
        else Files.move(staged.toPath(), target.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        sync(mediaRoot); sync(root)
        check(fingerprint(target, checkAccess) == record.candidate)
        checkAccess()
    }

    /** Only the durable database decides. Recovery intentionally completes even
     * after UI access is revoked; it restores private storage consistency. */
    fun recover(catalogIdentity: (String) -> PdfFileIdentity?) = synchronized(gate) {
        if (!exists(root)) return@synchronized
        requireDirectory(mediaRoot); requireDirectory(root)
        val allowed = setOf("intent", "intent.tmp", "original", "candidate")
        val children = requireNotNull(root.listFiles())
        check(children.all { it.name in allowed && regular(it) }) { "PDF_REWRITE_UNKNOWN_FILES" }
        if (!exists(manifest)) {
            // Protocol writes and syncs intent before any live-file change, and
            // removes intent last. No manifest means no replacement to resolve.
            cleanup(); return@synchronized
        }
        val record = read()
        val wanted = catalogIdentity(record.mediaId)
        check(wanted!=null || record.previous==null){"PDF_REWRITE_CATALOG_MISSING"}
        check(wanted == record.previous || wanted == record.candidate) { "PDF_REWRITE_CATALOG_CONFLICT" }
        val target = target(record.mediaId)
        val actual = if (exists(target)) fingerprint(target) else null
        if (actual != wanted) {
            check(actual == null || actual == record.previous || actual == record.candidate) {
                "PDF_REWRITE_LIVE_CONFLICT"
            }
            if(wanted==null){
                // The new catalog row never committed. Remove only the exact
                // bytes this journal created, never an unknown target.
                check(actual==record.candidate && target.delete()){"PDF_COPY_ROLLBACK_FAILED"}
            }else{
                val recovery = if (wanted == record.previous) backup else staged
                check(exists(recovery) && fingerprint(recovery) == wanted) { "PDF_REWRITE_RECOVERY_BYTES_MISSING" }
                Files.move(recovery.toPath(), target.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            }
            sync(mediaRoot); sync(root)
        }
        check(if(wanted==null)!exists(target) else fingerprint(target)==wanted) { "PDF_REWRITE_RECOVERY_FAILED" }
        // Only remove backups after independently verifying the catalog-owned
        // live bytes. A crash during cleanup is idempotent.
        cleanup()
    }

    private fun cleanup() {
        for (file in listOf(temporary, staged, backup)) if (exists(file)) {
            requireRegular(file); check(file.delete())
        }
        sync(root)
        if (exists(manifest)) { requireRegular(manifest); check(manifest.delete()); sync(root) }
        check(root.delete())
        sync(mediaRoot)
    }

    private fun read(): PdfReplacementRecord {
        requireDirectory(mediaRoot); requireDirectory(root); requireRegular(manifest)
        check(manifest.length() in 1..512)
        val parts = manifest.readLines(Charsets.UTF_8)
        check(parts.size == 6 && parts[0] == "1") { "PDF_REWRITE_INTENT_INVALID" }
        val previous=if(parts[2]=="0" && parts[3]=="-")null else PdfFileIdentity(parts[2].toLong(),parts[3])
        return PdfReplacementRecord(parts[1], previous,
            PdfFileIdentity(parts[4].toLong(),parts[5]))
    }

    private fun target(id: String): File {
        require(id.matches(Regex("[A-Za-z0-9_-]{1,100}")))
        val file = File(mediaRoot, "$id.bin")
        check(file.absoluteFile == file.canonicalFile && file.parentFile == mediaRoot)
        if (exists(file)) requireRegular(file)
        return file
    }

    private fun copyVerified(source: File, destination: File, expected: PdfFileIdentity, checkAccess: () -> Unit) {
        requireRegular(source)
        check(destination.createNewFile())
        requireRegular(destination)
        val digest = MessageDigest.getInstance("SHA-256")
        var count = 0L
        source.inputStream().use { input ->
            FileOutputStream(destination).use { output ->
                val buffer = ByteArray(256 * 1024)
                while (true) {
                    checkAccess()
                    val n = input.read(buffer)
                    if (n < 0) break
                    if (n == 0) continue
                    count = Math.addExact(count, n.toLong())
                    check(count <= expected.size)
                    output.write(buffer,0,n); digest.update(buffer,0,n)
                }
                output.flush(); output.fd.sync()
            }
        }
        check(PdfFileIdentity(count,hex(digest.digest())) == expected)
        check(fingerprint(destination,checkAccess) == expected)
        sync(root)
    }

    companion object {
        private val gate = Any()
        private fun exists(file: File) = Files.exists(file.toPath(), NOFOLLOW_LINKS)
        private fun regular(file: File) = file.absoluteFile == file.canonicalFile &&
            Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS)
        private fun requireRegular(file: File) { check(regular(file)) { "PDF_REWRITE_FILE_PATH" } }
        private fun requireDirectory(file: File) {
            check(file.absoluteFile == file.canonicalFile && Files.isDirectory(file.toPath(), NOFOLLOW_LINKS)) {
                "PDF_REWRITE_DIRECTORY_PATH"
            }
        }
        private fun sync(directory: File) {
            FileChannel.open(directory.toPath(),StandardOpenOption.READ).use { it.force(true) }
        }
        private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 255) }
        private fun fingerprint(file: File, checkAccess: () -> Unit = {}): PdfFileIdentity {
            requireRegular(file)
            val digest = MessageDigest.getInstance("SHA-256")
            var count = 0L
            val buffer = ByteArray(256 * 1024)
            file.inputStream().use { input ->
                while (true) {
                    checkAccess()
                    val n = input.read(buffer)
                    if (n < 0) break
                    if (n == 0) continue
                    count = Math.addExact(count,n.toLong()); digest.update(buffer,0,n)
                }
            }
            checkAccess(); check(count == file.length())
            return PdfFileIdentity(count,hex(digest.digest()))
        }

        /** Normal media APIs cannot use a live path while a rewrite is
         * unresolved. Corrupt manifests fail closed instead of guessing. */
        fun requireReadable(context: Context, storageName: String) {
            val journal = PdfReplacementJournal(context)
            if (!exists(journal.root)) return
            synchronized(gate) {
                if (!exists(journal.root)) return
                requireDirectory(journal.mediaRoot); requireDirectory(journal.root)
                if (!exists(journal.manifest)) return
                check(storageName != "${journal.read().mediaId}.bin") { "PDF_REWRITE_RECOVERY_REQUIRED" }
            }
        }
    }
}

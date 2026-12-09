package com.domenota.arcanum.storage

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import kotlin.coroutines.CoroutineContext

data class VerifiedFile(val uri: String, val sizeBytes: Long, val sha256: String)

class InsufficientStorageException(val availableBytes: Long, val requiredBytes: Long) :
    IOException("Недостаточно свободного места")

class StagingConflictException : IOException("Незавершённая копия не совпадает с источником")

/**
 * Adapted from ML PrivateFileStore at 7f72377bd6c7be8d2264d8825a19350246047de5.
 * Stores original bytes only. Imports never remove sources; explicit remove accepts owned targets only.
 * The transfer coordinator must durably commit the returned fingerprint before any cleanup.
 */
class PrivateFileStore(
    context: Context,
    private val freeBytes: () -> Long = { context.filesDir.usableSpace }
) {
    private val context = context.applicationContext
    private val filesDirectory = this.context.filesDir.canonicalFile
    private var directoryReady = false

    private fun directory(): File = synchronized(publicationLock) {
        val root = File(filesDirectory, "private-media")
        require(root.canonicalFile == root.absoluteFile && root.canonicalFile.parentFile == filesDirectory) {
            "Invalid private directory"
        }
        val created = !root.isDirectory
        if (created && !root.mkdirs()) throw IOException("Cannot create private media directory")
        if (created || !directoryReady) {
            // A synced file/child directory does not persist its own name in
            // the parent. Include the platform-created files/ entry too.
            val appData = filesDirectory.parentFile ?: throw IOException("Missing app data directory")
            syncDirectory(appData)
            syncDirectory(filesDirectory)
            directoryReady = true
        }
        root.canonicalFile
    }

    suspend fun importUri(
        id: String,
        sourceUri: String,
        expectedSize: Long? = null,
        onProgress: suspend (Long) -> Unit = {}
    ): VerifiedFile = importUriObserved(id,sourceUri,expectedSize,onProgress,{_,_->})

    suspend fun importUriObserved(id:String,sourceUri:String,expectedSize:Long?,
        onProgress:suspend (Long)->Unit,onVerification:suspend (Long,Long)->Unit):VerifiedFile = withContext(Dispatchers.IO) {
        val uri = Uri.parse(sourceUri)
        importStream(id, expectedSize, onProgress,onVerification) {
            when (uri.scheme) {
                "file" -> localFile(uri).inputStream()
                "content" -> context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open source")
                else -> throw IllegalArgumentException("Source must be a file or content URI")
            }
        }
    }

    suspend fun importFile(id: String, source: File): VerifiedFile = withContext(Dispatchers.IO) {
        require(source.isFile) { "Source must be a regular file" }
        importStream(id, source.length(), {}, {_,_->}) { source.inputStream() }
    }

    private suspend fun importStream(
        id: String,
        expectedSize: Long?,
        onProgress: suspend (Long) -> Unit,
        onVerification:suspend (Long,Long)->Unit,
        open: () -> InputStream
    ): VerifiedFile = importMutex.withLock { importLocked(id, expectedSize, onProgress, onVerification,open) }

    private suspend fun importLocked(
        id: String,
        expectedSize: Long?,
        onProgress: suspend (Long) -> Unit,
        onVerification:suspend (Long,Long)->Unit,
        open: () -> InputStream
    ): VerifiedFile {
        require(BASENAME.matches(id)) { "Invalid private media ID" }
        require(expectedSize == null || expectedSize >= 0L) { "Invalid expected size" }
        val name = if ('.' in id) id else "$id.bin"
        val root = directory()
        val target = File(root, name)
        val uri = Uri.fromFile(target).toString()
        require(file(uri) == target) { "Invalid private target" }
        val coroutineContext = currentCoroutineContext()

        // A retry verifies the existing bytes without allocating another full physical copy.
        if (Files.exists(target.toPath(), NOFOLLOW_LINKS)) {
            if (!target.isFile) throw IOException("Private media ID is not a regular file")
            val sourceHash = open().use { fingerprint(it, coroutineContext) }
            if (expectedSize != null && sourceHash.size != expectedSize) throw IOException("Source size changed")
            require(file(uri) == target)
            val savedHash = target.inputStream().use { fingerprint(it, coroutineContext) }
            if (savedHash.size != sourceHash.size || !MessageDigest.isEqual(savedHash.hash, sourceHash.hash)) {
                throw IOException("Private media ID already contains different bytes")
            }
            coroutineContext.ensureActive()
            syncDirectory(root)
            onProgress(savedHash.size)
            return VerifiedFile(uri, savedHash.size, hex(savedHash.hash))
        }

        // The canonical target name also canonicalizes aliases such as id/id.bin.
        // A process death can leave this one resumable file, never a new full copy per retry.
        val temporary = File(root, ".import-$name.tmp")
        val existing = Files.exists(temporary.toPath(), NOFOLLOW_LINKS)
        if (temporary.canonicalFile != temporary.absoluteFile ||
            (existing && !Files.isRegularFile(temporary.toPath(), NOFOLLOW_LINKS))) {
            throw IOException("Invalid private staging path")
        }
        val prefixLength = if (existing) temporary.length() else 0L
        if (expectedSize != null && prefixLength > expectedSize) throw StagingConflictException()
        if (!existing) requireSpace(expectedSize ?: 0L)
        else if (expectedSize != null && expectedSize > prefixLength) requireSpace(expectedSize - prefixLength)
        var created = false
        try {
            if (!existing) {
                if (!temporary.createNewFile()) throw IOException("Private staging conflict")
                created = true
                syncDirectory(root)
            }
            val digest = MessageDigest.getInstance("SHA-256")
            var length = 0L
            var reported = 0L
            var checkedAt = prefixLength
            open().use { input ->
                val buffer = ByteArray(IO_BUFFER_BYTES)
                if (prefixLength > 0L) {
                    temporary.inputStream().use { saved ->
                        val previous = ByteArray(IO_BUFFER_BYTES)
                        var remaining = prefixLength
                        while (remaining > 0L) {
                            coroutineContext.ensureActive()
                            val count = minOf(remaining, buffer.size.toLong()).toInt()
                            if (!readPrefix(saved, previous, count, coroutineContext) ||
                                !readPrefix(input, buffer, count, coroutineContext)) throw StagingConflictException()
                            for (index in 0 until count) {
                                if (previous[index] != buffer[index]) throw StagingConflictException()
                            }
                            digest.update(buffer, 0, count)
                            remaining -= count
                            length = Math.addExact(length, count.toLong())
                        }
                    }
                    onProgress(length) // Count only a prefix checked against the current source.
                    reported = length
                }
                coroutineContext.ensureActive()
                FileOutputStream(temporary, true).use { output ->
                    while (true) {
                        coroutineContext.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        val next = Math.addExact(length, count.toLong())
                        if (expectedSize != null && next > expectedSize) {
                            if (existing) throw StagingConflictException()
                            throw IOException("Source size changed")
                        }
                        if (length == prefixLength || length - checkedAt >= PROGRESS_STEP) {
                            requireSpace(count.toLong())
                            checkedAt = length
                        }
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        length = next
                        if (length - reported >= PROGRESS_STEP) {
                            onProgress(length)
                            reported = length
                        }
                    }
                    if (reported != length || length == 0L) onProgress(length)
                    output.flush()
                    output.fd.sync()
                }
            }
            val expectedHash = digest.digest()
            if (expectedSize != null && expectedSize != length) throw IOException("Source size changed")
            onVerification(0L,length)
            val actual = temporary.inputStream().use { input ->
                // Read back every byte, including the resumed prefix. No weaker proof.
                val digest=MessageDigest.getInstance("SHA-256")
                val buffer=ByteArray(IO_BUFFER_BYTES)
                var read=0L;var reported=0L
                while(true) {
                    coroutineContext.ensureActive()
                    val n=input.read(buffer)
                    if(n<0)break
                    if(n==0)continue
                    digest.update(buffer,0,n);read=Math.addExact(read,n.toLong())
                    if(read-reported>=PROGRESS_STEP){onVerification(read,length);reported=read}
                }
                onVerification(read,length)
                Fingerprint(read,digest.digest())
            }
            if (temporary.length() != length || actual.size != length ||
                !MessageDigest.isEqual(actual.hash, expectedHash)) {
                throw IOException("Private media verification failed")
            }
            coroutineContext.ensureActive()
            synchronized(publicationLock) {
                require(file(uri) == target) { "Invalid private target" }
                if (Files.exists(target.toPath(), NOFOLLOW_LINKS)) {
                    if (!target.isFile) throw IOException("Private target conflict")
                    val current = target.inputStream().use { fingerprint(it, coroutineContext) }
                    if (current.size != length || !MessageDigest.isEqual(current.hash, expectedHash)) {
                        throw IOException("Private media ID already contains different bytes")
                    }
                    // Both files are now verified identical; no ambiguous cleanup.
                    if (!temporary.delete()) throw IOException("Cannot finalize verified staging")
                } else if (!temporary.renameTo(target)) {
                    throw IOException("Cannot publish private media")
                }
                syncDirectory(root)
            }
            return VerifiedFile(uri, length, hex(expectedHash))
        } finally {
            // Abort owns a newly created file. A prior process's bytes survive a
            // failed/mismatching resume until a later verified publication or user decision.
            if (created) temporary.delete()
        }
    }

    private fun readPrefix(input: InputStream, buffer: ByteArray, count: Int,
                           coroutineContext: CoroutineContext): Boolean {
        var offset = 0
        while (offset < count) {
            coroutineContext.ensureActive()
            val read = input.read(buffer, offset, count - offset)
            if (read < 0) return false
            if (read > 0) offset += read
        }
        return true
    }

    private fun requireSpace(incomingBytes: Long) {
        val available = freeBytes().coerceAtLeast(0L)
        val required = if (incomingBytes > Long.MAX_VALUE - RESERVE_BYTES) Long.MAX_VALUE
                       else incomingBytes + RESERVE_BYTES
        if (available < required) throw InsufficientStorageException(available, required)
    }

    /** Verify a previously published file without reopening or modifying its source. */
    suspend fun verifyPublished(id: String, expectedSize: Long, expectedSha256: String): Boolean {
        require(Regex("[A-Za-z0-9_-]{1,100}").matches(id))
        return verifyStorageName("$id.bin", expectedSize, expectedSha256)
    }

    /** The name is from the catalog, but is still subject to the owned-path checks. */
    suspend fun verifyStorageName(name: String, expectedSize: Long, expectedSha256: String): Boolean =
        withContext(Dispatchers.IO) {
            require(BASENAME.matches(name))
            require(expectedSize >= 0L && Regex("[0-9a-f]{64}").matches(expectedSha256))
            val target = file(Uri.fromFile(File(directory(), name)).toString())
            if (!target.isFile || target.length() != expectedSize) return@withContext false
            val coroutineContext = currentCoroutineContext()
            val actual = target.inputStream().use { fingerprint(it, coroutineContext) }
            actual.size == expectedSize && hex(actual.hash) == expectedSha256
        }

    /**
     * Prepared copy-only export boundary. Destination is an exclusive new target
     * reserved by a future authorized adapter, never a caller-controlled raw path.
     * Adapter must not overwrite, alias the source, or expose a completed file
     * before verification. No production destination adapter is wired yet.
     */
    suspend fun copyToNewExport(name: String, expectedSize: Long, expectedSha256: String,
                                destination: ExportCopyTarget, isAuthorized: () -> Boolean,
                                onProgress: suspend (Long) -> Unit = {}): ExportCopyReceipt =
        copyToNewExportObserved(name,expectedSize,expectedSha256,destination,isAuthorized,{_,_->},onProgress)

    suspend fun copyToNewExportObserved(name:String,expectedSize:Long,expectedSha256:String,
        destination:ExportCopyTarget,isAuthorized:()->Boolean,
        onVerification:suspend (Long,Long)->Unit,onProgress:suspend (Long)->Unit={}):ExportCopyReceipt =
        withContext(Dispatchers.IO) {
            importMutex.withLock {
                require(BASENAME.matches(name))
                require(expectedSize >= 0L && Regex("[0-9a-f]{64}").matches(expectedSha256))
                val coroutineContext = currentCoroutineContext()
                fun checkAccess() {
                    coroutineContext.ensureActive()
                    if (!isAuthorized()) throw kotlinx.coroutines.CancellationException("Export authorization revoked")
                }
                checkAccess()
                val target = file(Uri.fromFile(File(directory(), name)).toString())
                if (!target.isFile || target.length() != expectedSize) throw IOException("Private source unavailable")
                val before = target.inputStream().use { fingerprint(it, coroutineContext, ::checkAccess) }
                if (before.size != expectedSize || hex(before.hash) != expectedSha256) {
                    throw IOException("Private source verification failed")
                }
                checkAccess()
                val available = destination.availableBytes()
                checkAccess()
                // Null is unknown, not zero or proof of sufficient capacity.
                if (available != null && available < expectedSize) {
                    throw InsufficientStorageException(available.coerceAtLeast(0L), expectedSize)
                }
                val digest = MessageDigest.getInstance("SHA-256")
                var copied = 0L
                var reported = 0L
                var opened = false
                checkAccess()
                destination.writeNewAndSync { output ->
                    check(!opened) { "Destination requested more than one write" }
                    opened = true
                    checkAccess()
                    require(file(Uri.fromFile(target).toString()) == target)
                    target.inputStream().use { input ->
                        val buffer = ByteArray(IO_BUFFER_BYTES)
                        while (true) {
                            checkAccess()
                            val count = input.read(buffer)
                            if (count < 0) break
                            if (count == 0) continue
                            checkAccess()
                            val next = Math.addExact(copied, count.toLong())
                            if (next > expectedSize) throw IOException("Private source changed")
                            output.write(buffer, 0, count)
                            digest.update(buffer, 0, count)
                            copied = next
                            if (copied - reported >= PROGRESS_STEP) {
                                onProgress(copied)
                                reported = copied
                            }
                        }
                    }
                    checkAccess()
                    if (copied != expectedSize || hex(digest.digest()) != expectedSha256) {
                        throw IOException("Private source changed during export")
                    }
                    if (reported != copied || copied == 0L) onProgress(copied)
                    checkAccess()
                    output.flush()
                }
                checkAccess()
                check(opened) { "Destination did not execute its write" }
                onVerification(0L,expectedSize)
                val actual = destination.openReadBack().use { input ->
                    val hash=MessageDigest.getInstance("SHA-256")
                    val buffer=ByteArray(IO_BUFFER_BYTES)
                    var size=0L;var reported=0L
                    while(true) {
                        checkAccess()
                        val n=input.read(buffer)
                        if(n<0)break
                        if(n==0)continue
                        checkAccess()
                        size=Math.addExact(size,n.toLong())
                        if(size>expectedSize)throw IOException("Export destination size changed")
                        hash.update(buffer,0,n)
                        if(size-reported>=PROGRESS_STEP){onVerification(size,expectedSize);reported=size}
                    }
                    onVerification(size,expectedSize)
                    Fingerprint(size,hash.digest())
                }
                checkAccess()
                if (actual.size != expectedSize || hex(actual.hash) != expectedSha256) {
                    throw IOException("Export destination verification failed")
                }
                ExportCopyReceipt(actual.size, hex(actual.hash))
            }
        }

    /** Resolve a catalog basename from the same canonical root as import.
     * Raw external URI/path validation remains unchanged. Never follow a child symlink.
     */
    fun fileByStorageName(name: String): File {
        require(BASENAME.matches(name)) { "Invalid private media name" }
        return file(Uri.fromFile(File(directory(), name)).toString())
    }

    fun owns(uri: String): Boolean = try { file(uri); true } catch (_: Exception) { false }

    /** Includes missing targets for idempotent crash recovery; rejects traversal and links. */
    fun file(uri: String): File {
        val candidate = localFile(Uri.parse(uri))
        require(candidate.path.split('/').none { it == "." || it == ".." }) { "Traversal is forbidden" }
        val root = directory()
        require(BASENAME.matches(candidate.name) && candidate.parentFile?.canonicalFile == root) {
            "URI is outside private media"
        }
        val canonical = candidate.canonicalFile
        require(canonical.parentFile == root && canonical == candidate.absoluteFile) {
            "URI is not a canonical private media file"
        }
        PdfReplacementJournal.requireReadable(context, candidate.name)
        return canonical
    }

    suspend fun remove(uri: String): Boolean = withContext(Dispatchers.IO) {
        val target = file(uri)
        if (Files.notExists(target.toPath(), NOFOLLOW_LINKS)) {
            syncDirectory(directory())
            true
        } else if (target.isFile && target.delete()) {
            syncDirectory(directory())
            true
        } else false
    }

    private fun localFile(uri: Uri): File {
        require(uri.scheme == "file" && uri.authority.isNullOrEmpty() && uri.query == null && uri.fragment == null) {
            "Expected a local file URI"
        }
        val path = requireNotNull(uri.path) { "Missing file path" }
        require(path.startsWith('/')) { "Expected an absolute file path" }
        return File(path)
    }

    private data class Fingerprint(val size: Long, val hash: ByteArray)

    private fun fingerprint(input: InputStream, coroutineContext: CoroutineContext,
                            checkAccess: () -> Unit = {}): Fingerprint {
        val digest = MessageDigest.getInstance("SHA-256")
        var size = 0L
        val buffer = ByteArray(IO_BUFFER_BYTES)
        while (true) {
            coroutineContext.ensureActive()
            checkAccess()
            val count = input.read(buffer)
            if (count < 0) break
            if (count == 0) continue
            checkAccess()
            digest.update(buffer, 0, count)
            size = Math.addExact(size, count.toLong())
        }
        return Fingerprint(size, digest.digest())
    }

    private fun syncDirectory(root: File) {
        FileChannel.open(root.toPath(), StandardOpenOption.READ).use { it.force(true) }
    }

    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private companion object {
        val BASENAME = Regex("[A-Za-z0-9_-]{1,100}(\\.[A-Za-z0-9]{1,10})?")
        const val RESERVE_BYTES = 32L * 1024 * 1024
        const val PROGRESS_STEP = 1024L * 1024
        const val IO_BUFFER_BYTES = 256 * 1024
        val publicationLock = Any()
        val importMutex = Mutex()
    }
}

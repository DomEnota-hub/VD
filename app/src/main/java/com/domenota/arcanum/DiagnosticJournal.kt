package com.domenota.arcanum

import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

internal enum class DiagnosticArea { APP, IMPORT, EXPORT, MOVE, PERMISSION, VIEWER, SECURITY, STORAGE, UI }
internal enum class DiagnosticLevel { INFO, WARNING, ERROR }
internal enum class DiagnosticEvent(val level: DiagnosticLevel = DiagnosticLevel.INFO) {
    PROCESS_STARTED, PROCESS_CRASH(DiagnosticLevel.ERROR),
    RUN_STARTED, RUN_FINISHED, STOP_REQUESTED, RUN_FAILED(DiagnosticLevel.ERROR),
    COPY_PROGRESS, COPY_VERIFYING, COPY_VERIFIED, POLICY_SKIP, POLICY_KEEP_BOTH, POLICY_ASK,
    DUPLICATE_RESOLVED, DUPLICATE_UNRESOLVED(DiagnosticLevel.WARNING),
    MOVE_PREPARING, MOVE_CANDIDATES, MOVE_PREPARED, MOVE_RESULT,
    MOVE_PRIVATE_UNVERIFIED(DiagnosticLevel.WARNING), MOVE_SOURCE_CHANGED(DiagnosticLevel.WARNING),
    MOVE_PERMISSION_DENIED(DiagnosticLevel.WARNING), MOVE_PROOF_FAILED(DiagnosticLevel.WARNING),
    MOVE_INTERRUPTED(DiagnosticLevel.WARNING),
    PERMISSION_GRANTED, PERMISSION_DENIED(DiagnosticLevel.WARNING),
    SESSION_AVAILABLE, SESSION_UNAVAILABLE, SCREEN_LOCKED,
    VIEWER_OPENED, VIEWER_CHROME, VIEWER_FILE_READY, VIEWER_FILE_FAILED(DiagnosticLevel.ERROR),
    VIDEO_READY, VIDEO_FAILED(DiagnosticLevel.ERROR), THUMBNAIL_READY, THUMBNAIL_FAILED(DiagnosticLevel.WARNING),
    UI_DESTINATION, CATALOG_FAILED(DiagnosticLevel.ERROR), EXPORT_SOURCE_CHECK, EXPORT_PUBLICATION_CHECK, EXPORT_REMOVING,
    MOVE_SOURCE_METADATA_INVALID(DiagnosticLevel.WARNING), MOVE_SOURCE_IDENTITY_UNAVAILABLE(DiagnosticLevel.WARNING)
}

/** Fixed event vocabulary, opaque generated UUIDs and numbers only.
 * Never accept a raw exception, URI, media name, source path or user-entered text.
 */
internal data class DiagnosticEntry(
    val time: Long, val area: DiagnosticArea, val event: DiagnosticEvent,
    val operation: UUID? = null, val value: Long? = null, val total: Long? = null,
    val durationMs: Long? = null
) {
    fun encode(): String = listOf(time, area.name, event.name, operation ?: "-",
        value ?: "-", total ?: "-", durationMs ?: "-").joinToString("\t")
    companion object {
        fun decode(line: String): DiagnosticEntry? = runCatching {
            val p = line.split('\t')
            require(p.size == 7)
            DiagnosticEntry(p[0].toLong(), DiagnosticArea.valueOf(p[1]), DiagnosticEvent.valueOf(p[2]),
                p[3].takeUnless { it == "-" }?.let(UUID::fromString),
                p[4].takeUnless { it == "-" }?.toLong(),
                p[5].takeUnless { it == "-" }?.toLong(),
                p[6].takeUnless { it == "-" }?.toLong())
        }.getOrNull()
    }
}

/** App-private, bounded two-file rotation. No Room dependency and no network. */
internal class DiagnosticDisk(private val directory: File, private val maxBytes: Long = 512 * 1024L) {
    private val current get() = File(directory, "events.tsv")
    private val previous get() = File(directory, "events.previous.tsv")
    private val crash get() = File(directory, "crash.tsv")
    init { require(maxBytes in 256L..(4L * 1024 * 1024)) }

    @Synchronized fun append(entry: DiagnosticEntry) {
        check(directory.isDirectory || directory.mkdirs())
        val payload = (entry.encode() + "\n").toByteArray(Charsets.UTF_8)
        require(payload.size <= maxBytes)
        if (current.length() + payload.size > maxBytes) {
            if (previous.exists()) check(previous.delete())
            if (current.exists()) check(current.renameTo(previous))
        }
        FileOutputStream(current, true).use { it.write(payload) }
    }

    /** Tiny independent record; never wait for the background log queue on a crash. */
    fun markCrash(now: Long) {
        if (!directory.isDirectory && !directory.mkdirs()) return
        val payload = (DiagnosticEntry(now, DiagnosticArea.APP, DiagnosticEvent.PROCESS_CRASH).encode() + "\n")
            .toByteArray(Charsets.UTF_8)
        FileOutputStream(crash, false).use { it.write(payload); it.fd.sync() }
    }

    @Synchronized fun snapshot(): List<DiagnosticEntry> =
        listOf(previous, current, crash).flatMap { file ->
            if (!file.isFile || file.length() > maxBytes) emptyList()
            else file.readLines(Charsets.UTF_8).mapNotNull(DiagnosticEntry::decode)
        }.sortedBy { it.time }

    @Synchronized fun clear() {
        listOf(previous, current, crash).forEach { if (it.exists()) check(it.delete()) }
    }

    fun readExtended(): Boolean = File(directory, "extended").isFile
    fun writeExtended(value: Boolean) {
        val marker = File(directory, "extended")
        if (value) {
            check(directory.isDirectory || directory.mkdirs())
            if (!marker.exists()) check(marker.createNewFile())
        } else if (marker.exists()) check(marker.delete())
    }
}

/** Bounded asynchronous recording. Dropped events are counted; logging failure never
 * changes authorization, transfer outcomes or the ability to keep an original.
 */
internal class DiagnosticJournal(private val disk: DiagnosticDisk) {
    private val dropped = AtomicLong(0)
    private val epoch = AtomicLong(0)
    private val writeLock = Any()
    private val writer = ThreadPoolExecutor(1, 1, 10L, TimeUnit.SECONDS,
        ArrayBlockingQueue<Runnable>(256), { task -> Thread(task, "ArcanumDiagnostic").apply { isDaemon = true } },
        { _, _ -> dropped.incrementAndGet() }).apply { allowCoreThreadTimeOut(true) }
    @Volatile var extended: Boolean = runCatching { disk.readExtended() }.getOrDefault(false)
        private set

    fun record(area: DiagnosticArea, event: DiagnosticEvent, batch: String? = null,
        value: Long? = null, total: Long? = null, durationMs: Long? = null, verbose: Boolean = false) {
        if (verbose && !extended) return
        val operation = batch?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        val entry = DiagnosticEntry(System.currentTimeMillis(), area, event, operation, value, total, durationMs)
        val generation = epoch.get()
        runCatching { writer.execute {
            synchronized(writeLock) {
                if (epoch.get() == generation && runCatching { disk.append(entry) }.isFailure) dropped.incrementAndGet()
            }
        } }
            .onFailure { dropped.incrementAndGet() }
    }

    fun snapshot(): List<DiagnosticEntry> = disk.snapshot()
    fun droppedCount(): Long = dropped.get()
    fun setExtended(value: Boolean) { disk.writeExtended(value); extended = value }
    fun clear() = synchronized(writeLock) { epoch.incrementAndGet(); disk.clear(); dropped.set(0); Unit }
    fun markCrash() { runCatching { disk.markCrash(System.currentTimeMillis()) } }
}

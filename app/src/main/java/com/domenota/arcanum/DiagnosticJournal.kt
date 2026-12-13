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
    PROCESS_STARTED, APP_VERSION_CHANGED, PROCESS_CRASH(DiagnosticLevel.ERROR),
    IMPORT_ITEM_FAILED(DiagnosticLevel.WARNING), VIDEO_FRAME_READY, VIDEO_FRAME_FAILED(DiagnosticLevel.WARNING), VIDEO_PREVIEW_DEFERRED(DiagnosticLevel.WARNING),
    PURGE_STARTED, PURGE_FINISHED, PURGE_FAILED(DiagnosticLevel.ERROR), MOVE_ROUTE_UNSUPPORTED(DiagnosticLevel.WARNING), VIEWER_MOUNT, VIEWER_UNMOUNT, PLAYER_ATTACH, PLAYER_RELEASE, UI_ACTION_FAILED(DiagnosticLevel.ERROR),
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
    VIDEO_FIRST_FRAME, VIDEO_READY, PLAYER_SOURCE_SET, VIDEO_SEEK_REQUEST, VIDEO_SEEK_DISCONTINUITY, VIDEO_SEEK_READY, VIDEO_SEEK_FRAME, VIDEO_SEEK_SAMPLE_EXPIRED, VIDEO_FAILED(DiagnosticLevel.ERROR), THUMBNAIL_READY, THUMBNAIL_FAILED(DiagnosticLevel.WARNING),
    UI_DESTINATION, CATALOG_FAILED(DiagnosticLevel.ERROR), EXPORT_SOURCE_CHECK, EXPORT_PUBLICATION_CHECK, EXPORT_REMOVING,
    MOVE_SOURCE_METADATA_INVALID(DiagnosticLevel.WARNING), MOVE_SOURCE_IDENTITY_UNAVAILABLE(DiagnosticLevel.WARNING),
    VIDEO_OPEN_TIMEOUT(DiagnosticLevel.ERROR), VIDEO_PREVIEW_STARTED, VIDEO_PREVIEW_READY, VIDEO_PREVIEW_FAILED(DiagnosticLevel.ERROR), VIDEO_PREVIEW_CANCELLED,
    PLAYER_BOUND, PLAYER_VIEW_RELEASE, PLAYER_HOST_LAYOUT, PLAYER_HOST_CREATED, PLAYER_PREPARE, VIEWER_BOUNDS, WINDOW_BOUNDS, DIRECTORY_ACTION, DIRECTORY_APPLIED, AVATAR_APPLY, AVATAR_SAVED
}

/** Fixed event vocabulary, opaque generated UUIDs and numbers only.
 * Never accept a raw exception, URI, media name, source path or user-entered text.
 */
internal data class DiagnosticVersion(val name:String,val code:Int,val commit:String) {
    init {
        require(name.matches(Regex("[A-Za-z0-9._-]{1,64}")) && code>0)
        require(commit.matches(Regex("[A-Za-z0-9._-]{1,64}")))
    }
    fun key()="$name:$code:$commit"
    companion object {
        fun current()=DiagnosticVersion(BuildConfig.VERSION_NAME,BuildConfig.VERSION_CODE,
            BuildConfig.SOURCE_COMMIT.takeIf{it.matches(Regex("[A-Za-z0-9._-]{1,64}"))} ?: "unknown")
    }
}

internal data class DiagnosticEntry(
    val time: Long, val area: DiagnosticArea, val event: DiagnosticEvent,
    val operation: UUID? = null, val value: Long? = null, val total: Long? = null,
    val durationMs: Long? = null, val version:DiagnosticVersion?=null
) {
    fun encode(): String = listOf(time, area.name, event.name, operation ?: "-",
        value ?: "-", total ?: "-", durationMs ?: "-", version?.name ?: "-", version?.code ?: "-", version?.commit ?: "-").joinToString("\t")
    companion object {
        fun decode(line: String): DiagnosticEntry? = runCatching {
            val p = line.split('\t')
            require(p.size == 7 || p.size == 10)
            val version=if(p.size==10 && p[7]!="-")DiagnosticVersion(p[7],p[8].toInt(),p[9]) else null
            DiagnosticEntry(p[0].toLong(), DiagnosticArea.valueOf(p[1]), DiagnosticEvent.valueOf(p[2]),
                p[3].takeUnless { it == "-" }?.let(UUID::fromString),
                p[4].takeUnless { it == "-" }?.toLong(),
                p[5].takeUnless { it == "-" }?.toLong(),
                p[6].takeUnless { it == "-" }?.toLong(),version)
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
    fun markCrash(now: Long,version:DiagnosticVersion?=null) {
        if (!directory.isDirectory && !directory.mkdirs()) return
        val payload = (DiagnosticEntry(now, DiagnosticArea.APP, DiagnosticEvent.PROCESS_CRASH,version=version).encode() + "\n")
            .toByteArray(Charsets.UTF_8)
        FileOutputStream(crash, false).use { it.write(payload); it.fd.sync() }
    }

    @Synchronized fun snapshot(): List<DiagnosticEntry> =
        listOf(previous, current, crash).flatMap { file ->
            if (!file.isFile || file.length() > maxBytes) emptyList()
            else file.readLines(Charsets.UTF_8).mapNotNull(DiagnosticEntry::decode)
        }.sortedBy { it.time }

    @Synchronized fun clear() {
        listOf(previous, current, crash, File(directory,"crash-detail.txt"), File(directory,"crash-detail.tmp")).forEach { if (it.exists()) check(it.delete()) }
    }

    fun writeCrashDetails(text: String) {
        if (!directory.isDirectory && !directory.mkdirs()) return
        val target = File(directory, "crash-detail.txt")
        val temp = File(directory, "crash-detail.tmp")
        val bytes = text.toByteArray(Charsets.UTF_8)
        if (bytes.size > 65536) return
        FileOutputStream(temp, false).use { it.write(bytes); it.fd.sync() }
        java.nio.file.Files.move(temp.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }

    fun crashDetails(): String? = File(directory, "crash-detail.txt").takeIf { it.isFile && it.length() <= 65536 }?.readText(Charsets.UTF_8)

    // Persist only build identity, independently of event rotation and manual clear.
    @Synchronized fun hasHistory():Boolean=listOf(current,previous,crash).any{it.isFile && it.length()>0L}
    @Synchronized fun noteVersion(version:DiagnosticVersion):DiagnosticVersion? {
        check(directory.isDirectory || directory.mkdirs())
        val marker=File(directory,"last-build.tsv")
        val previous=runCatching{
            if(!marker.isFile || marker.length()>256L)null else marker.readText().trim().split('\t').let{
                require(it.size==3);DiagnosticVersion(it[0],it[1].toInt(),it[2])
            }
        }.getOrNull()
        if(previous!=version){
            val temp=File(directory,"last-build.tmp")
            try{
                FileOutputStream(temp,false).use{it.write(listOf(version.name,version.code,version.commit).joinToString("\t").toByteArray(Charsets.UTF_8));it.fd.sync()}
                java.nio.file.Files.move(temp.toPath(),marker.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            }finally{temp.delete()}
        }
        return previous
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
internal class DiagnosticJournal(private val disk: DiagnosticDisk,private val version:DiagnosticVersion=DiagnosticVersion.current()) {
    private val sessionId = UUID.randomUUID()
    private val breadcrumbs = java.util.concurrent.atomic.AtomicReference<List<DiagnosticEntry>>(emptyList())
    private val dropped = AtomicLong(0)
    private val epoch = AtomicLong(0)
    private val writeLock = Any()
    private val writer = ThreadPoolExecutor(1, 1, 10L, TimeUnit.SECONDS,
        ArrayBlockingQueue<Runnable>(256), { task -> Thread(task, "ArcanumDiagnostic").apply { isDaemon = true } },
        { _, _ -> dropped.incrementAndGet() }).apply { allowCoreThreadTimeOut(true) }
    @Volatile var extended: Boolean = runCatching { disk.readExtended() }.getOrDefault(false)
        private set

    fun startProcess(){
        // Queue on the same writer so the transition precedes PROCESS_STARTED.
        val generation=epoch.get()
        runCatching{writer.execute{
            synchronized(writeLock){
                if(epoch.get()==generation)runCatching{
                    val hadHistory=disk.hasHistory()
                    val previous=disk.noteVersion(version)
                    if((previous!=null && previous!=version) || (previous==null && hadHistory))disk.append(DiagnosticEntry(System.currentTimeMillis(),DiagnosticArea.APP,
                        DiagnosticEvent.APP_VERSION_CHANGED,value=previous?.code?.toLong(),total=version.code.toLong(),version=version))
                }.onFailure{dropped.incrementAndGet()}
            }
        }}.onFailure{dropped.incrementAndGet()}
        record(DiagnosticArea.APP,DiagnosticEvent.PROCESS_STARTED)
    }

    fun record(area: DiagnosticArea, event: DiagnosticEvent, batch: String? = null,
        value: Long? = null, total: Long? = null, durationMs: Long? = null, verbose: Boolean = false) {
        if (verbose && !extended) return
        val operation = batch?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        val entry = DiagnosticEntry(System.currentTimeMillis(), area, event, operation, value, total, durationMs,version)
        breadcrumbs.updateAndGet { (it + entry).takeLast(48) }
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
    fun clear() = synchronized(writeLock) { epoch.incrementAndGet(); disk.clear(); breadcrumbs.set(emptyList()); dropped.set(0); Unit }
    fun crashDetails(): String? = runCatching { disk.crashDetails() }.getOrNull()
    fun markCrash(error: Throwable? = null, mainThread: Boolean = false) {
        runCatching { disk.markCrash(System.currentTimeMillis(),version) }
        if(error == null)return
        runCatching {
            val safe = Regex("[A-Za-z0-9_.$<>-]{1,240}")
            fun token(s:String?) = s?.takeIf { safe.matches(it) } ?: "unknown"
            fun technicalClass(s:String):String = if(listOf("com.domenota.arcanum.","android.","androidx.","java.","javax.","kotlin.","kotlinx.","dalvik.","libcore.","org.sqlite.","io.legere.").any {s.startsWith(it)}) token(s) else "external"
            val seen = java.util.IdentityHashMap<Throwable,Boolean>()
            val body = buildString {
                appendLine("time=" + System.currentTimeMillis())
                appendLine("session="+sessionId)
                appendLine("version="+BuildConfig.VERSION_NAME+" ("+BuildConfig.VERSION_CODE+")")
                appendLine("commit="+BuildConfig.SOURCE_COMMIT)
                appendLine("dropped="+dropped.get())
                appendLine("thread=" + if(mainThread) "main" else "background")
                var cause:Throwable?=error
                repeat(6) {
                    val current=cause ?: return@repeat
                    if(seen.put(current,true)!=null){cause=null;return@repeat}
                    appendLine("exception=" + technicalClass(current.javaClass.name))
                    val message=current.message.orEmpty()
                    val reason=when {
                        message.contains("LayoutNode should be attached to an owner")->"COMPOSE_LAYOUT_DETACHED"
                        message.contains("ENOSPC")->"NO_SPACE"
                        current is SecurityException->"PERMISSION_OR_ACCESS"
                        else->"UNCLASSIFIED"
                    }
                    appendLine("reason="+reason)
                    val frames=current.stackTrace.toList()
                    (frames.take(64)+frames.drop(64).filter{it.className.startsWith("com.domenota.arcanum.")}.take(24)+frames.drop(64).takeLast(16)).distinct().forEach {frame->
                        val cls=technicalClass(frame.className)
                        appendLine(cls+"."+(if(cls=="external") "unknown" else token(frame.methodName))+":"+frame.lineNumber)
                    }
                    cause=current.cause
                }
                appendLine("recent_events:")
                breadcrumbs.get().forEach {appendLine(it.encode())}
            }
            disk.writeCrashDetails(body)
        }
    }
}

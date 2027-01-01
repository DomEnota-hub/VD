package com.domenota.arcanum

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import androidx.annotation.RequiresApi
import com.domenota.arcanum.database.ImportMode
import com.domenota.arcanum.database.SourceRemovalRoute
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import com.domenota.arcanum.storage.PrivateFileStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Only confirmed queue operations are admitted. MediaStore removal also requires a correlated system grant. */
class ImportService : Service() {
    private data class Command(val runId: String, val batchId: String, val mode: ImportStartMode, val gallery: ConfirmedGalleryImport?)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val commands = Channel<Command>(32)
    private val ownedRuns = ConcurrentHashMap.newKeySet<String>()
    private val main = Handler(Looper.getMainLooper())
    private val powerLock = Any()
    private lateinit var wakeLock: PowerManager.WakeLock
    private var lease: Job? = null
    @Volatile private var closing = false
    private var foreground = false
    private var lastStartId = 0
    private val app get() = application as ArcanumApplication

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.import_notification_channel), NotificationManager.IMPORTANCE_LOW))
        wakeLock = getSystemService(PowerManager::class.java).newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK, "Arcanum:Import").apply { setReferenceCounted(false) }
        scope.launch {
            for (command in commands) {
                try {
                    if (app.importRuntime.isActive(command.runId)) executeCommand(command)
                } catch (_: CancellationException) {
                    currentCoroutineContext().ensureActive()
                } catch (_: Exception) {
                    app.importRuntime.report(command.batchId, "IMPORT_SERVICE_FAILED")
                } finally {
                    app.importRuntime.finish(command.runId)
                    ownedRuns.remove(command.runId)
                    main.post { stopIfIdle() }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        val batch = intent?.getStringExtra(EXTRA_BATCH)
        val permit = intent?.getStringExtra(EXTRA_PERMIT)
        val mode = intent?.getStringExtra(EXTRA_MODE)?.let { value -> ImportStartMode.entries.firstOrNull { it.name == value } }
            ?: ImportStartMode.QUEUE
        if (closing || intent?.action != ACTION_RUN || batch == null || permit == null ||
            !app.importPermits.take(batch, permit)) {
            if(batch!=null && batch in app.importRuntime.execution.value.starting)app.importRuntime.report(batch,"IMPORT_START_REJECTED")
            stopIfIdle()
            return START_NOT_STICKY
        }
        var admitted: Command? = null
        try {
            ensureForeground() // Before Room or any provider/private-file access.
            val gallery = if (mode == ImportStartMode.GALLERY) requireNotNull(app.takeGallery(batch)) else null
            val command = Command(UUID.randomUUID().toString(), batch, mode, gallery)
            if (!app.importRuntime.register(command.runId, batch)) {
                if(batch in app.importRuntime.execution.value.starting)app.importRuntime.report(batch,"IMPORT_START_REJECTED")
                stopIfIdle()
                return START_NOT_STICKY
            }
            ownedRuns.add(command.runId)
            admitted = command
            renewPowerLease()
            if (lease == null) lease = scope.launch {
                while (true) { delay(5 * 60_000L); renewPowerLease() }
            }
            if (!commands.trySend(command).isSuccess) {
                ownedRuns.remove(command.runId)
                app.importRuntime.finish(command.runId)
                app.importRuntime.report(batch, "IMPORT_SERVICE_UNAVAILABLE")
                stopIfIdle()
            }
            admitted = null // Delivery now belongs to the worker, or has already been rolled back.
        } catch (_: Exception) {
            admitted?.let {
                ownedRuns.remove(it.runId)
                app.importRuntime.finish(it.runId)
            }
            app.importRuntime.report(batch, "FOREGROUND_START_DENIED")
            stopIfIdle()
        }
        return START_NOT_STICKY
    }

    private suspend fun executeCommand(command: Command) {
        val batch = command.batchId
        val job = requireNotNull(currentCoroutineContext()[Job])
        val active = { job.isActive && app.importRuntime.isActive(command.runId) }
        if (command.mode == ImportStartMode.PREPARE_MOVE || command.mode == ImportStartMode.FINISH_MOVE) {
            if (Build.VERSION.SDK_INT >= 30 && TransferAcceptance.EXTERNAL_SOURCE_REMOVAL) {
                if (command.mode == ImportStartMode.PREPARE_MOVE) prepareGalleryMove(batch, active)
                else finishGalleryMove(batch, active)
            }
            return
        }
        command.gallery?.let { selection ->
            ImportPolicyStore(app).record(batch, selection.policy)
            ImportSelectionQueue(app.catalog.importDao(), active)
                .enqueue(selection.sources.sortedBy { it.uri }, selection.mode, batch, selection.series, selection.assignments)
        }
        execute(command)
        if (Build.VERSION.SDK_INT >= 30 && TransferAcceptance.EXTERNAL_SOURCE_REMOVAL &&
            (command.gallery?.mode == ImportMode.MOVE || command.mode == ImportStartMode.RESUME_GALLERY) && active()) {
            val dao = app.catalog.importDao()
            val summary = dao.observeProgress(batch).first()
            if (summary?.mode == "MOVE" && summary.runState == "READY" &&
                summary.queuedCount + summary.copyingCount + summary.verifiedCount + summary.committedCount + summary.duplicateCount == 0 &&
                dao.mediaMoveCandidates(batch, 1).isNotEmpty()) {
                prepareGalleryMove(batch, active)
            }
        }
    }

    @RequiresApi(30)
    private suspend fun prepareGalleryMove(batch: String, active: () -> Boolean) {
        if (!app.galleryMove.beginPreparation(batch)) return
        var published = false
        var preparedIds = emptyList<String>()
        try {
            val source = AndroidMoveSources(app, SourceRemovalRoute.MEDIASTORE)
            val prepared = moveCompletion(active).prepareMediaStoreBatch(batch, source) { done, total ->
                moveProgress(batch, done, total)
            }
            preparedIds = prepared.prepared.map { it.attemptId }
            currentCoroutineContext().ensureActive()
            if (!active()) throw CancellationException("MOVE preparation interrupted")
            app.galleryMove.prepared(batch, prepared)
            published = true
            main.post {
                val ready = app.galleryMove.state.value as? GalleryMove.Ready
                if (ready?.batchId == batch) {
                    try { MoveConsentNotice.show(this, batch) } catch (_: SecurityException) { /* Notifications may be disabled. */ }
                }
            }
        } finally {
            if (!published) closeGalleryMove(batch, preparedIds)
        }
    }

    @RequiresApi(30)
    private suspend fun finishGalleryMove(batch: String, active: () -> Boolean) {
        val consent = app.galleryMove.beginFinish(batch) ?: return
        val entries = consent.batch.prepared
        try {
            val source = AndroidMoveSources(app, SourceRemovalRoute.MEDIASTORE)
            val completion = moveCompletion(active)
            val result = requireNotNull(consent.result)
            var removed = 0
            for ((index, entry) in entries.withIndex()) {
                currentCoroutineContext().ensureActive()
                if (!active()) break
                if (completion.finishMediaStoreWriteResult(entry, result, source)) removed++
                moveProgress(batch, index + 1, entries.size)
            }
            app.diagnostics.record(DiagnosticArea.MOVE, DiagnosticEvent.MOVE_RESULT, batch, removed.toLong(), entries.size.toLong())
        } finally {
            closeGalleryMove(batch, entries.map { it.attemptId })
        }
    }

    private fun moveCompletion(active: () -> Boolean) = MoveCompletion(
        app.catalog, PrivateFileStore(app), active, { TransferAcceptance.EXTERNAL_SOURCE_REMOVAL }, app.diagnostics)

    private suspend fun closeGalleryMove(batch: String, unexecuted: List<String> = emptyList()) = withContext(NonCancellable) {
        try {
            TransferCoordinator.consumer.withLock {
                val removals = app.catalog.sourceRemovalDao()
                if (unexecuted.isNotEmpty()) removals.releaseUnusedWriteRequests(unexecuted)
                removals.recoverInterrupted(System.currentTimeMillis(), batch)
            }
        } finally {
            app.galleryMove.complete(batch)
        }
    }

    private fun moveProgress(batch: String, done: Int, total: Int) {
        app.galleryMove.progress(batch, done, total)
        if (done == 0 || done == total || done % 10 == 0) main.post {
            if (foreground && app.galleryMove.state.value?.batchId == batch) {
                val progress = app.galleryMove.state.value?.progress ?: return@post
                getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(progress))
            }
        }
    }

    private suspend fun execute(command: Command) = coroutineScope {
        val coordinator = TransferCoordinator(app.catalog.importDao(), PrivateImportFiles(PrivateFileStore(app)) { row ->
                originalImportUri(app,row.sourceUri)
            },
            { app.importRuntime.isActive(command.runId) }).apply{
                onItemFailure={batch,reason->app.diagnostics.record(DiagnosticArea.IMPORT,DiagnosticEvent.IMPORT_ITEM_FAILED,batch,value=reason)}
            }
        val observer = launch { coordinator.progress.collect { app.importRuntime.progress(command.runId, it) } }
        try {
            val policy=ImportPolicyStore(app).read(command.batchId)
            app.diagnostics.record(DiagnosticArea.IMPORT, when(policy) {
                ImportDuplicatePolicy.SKIP -> DiagnosticEvent.POLICY_SKIP
                ImportDuplicatePolicy.KEEP_BOTH -> DiagnosticEvent.POLICY_KEEP_BOTH
                ImportDuplicatePolicy.ASK -> DiagnosticEvent.POLICY_ASK
            }, command.batchId)
            val dao=app.catalog.importDao()
            val active={app.importRuntime.isActive(command.runId)}
            while(active()) {
                if(dao.batch(command.batchId)?.runState!="READY")break
                // Resolve durable conflicts first, even after process death. Never
                // claim another source while an automatic decision has failed.
                val pending=dao.duplicateWork(command.batchId,100)
                if(pending.isNotEmpty()) {
                    if(policy==ImportDuplicatePolicy.ASK)break
                    var blocked=false
                    for(row in pending) {
                        if(!active() || dao.batch(command.batchId)?.runState!="READY"){blocked=true;break}
                        try {
                            when(policy) {
                                ImportDuplicatePolicy.SKIP -> {
                                    check(TransferAcceptance.PRIVATE_SOURCE_REMOVAL &&
                                        row.errorCode in setOf("DUPLICATE_ACTIVE","DUPLICATE_IN_TRASH"))
                                    DuplicateSkipCoordinator(app.catalog,PrivateFileStore(app),active).skip(row)
                                }
                                ImportDuplicatePolicy.KEEP_BOTH -> {
                                    check(row.state=="DUPLICATE_PENDING")
                                    coordinator.keepBothDuplicate(row,moveEligible=true)
                                }
                                ImportDuplicatePolicy.ASK -> error("EXPLICIT_CHOICE_REQUIRED")
                            }
                            check(dao.item(row.id)?.state !in setOf("DUPLICATE_PENDING","DUPLICATE_SKIPPING"))
                            app.diagnostics.record(DiagnosticArea.IMPORT,DiagnosticEvent.DUPLICATE_RESOLVED,command.batchId)
                        }catch(c:CancellationException){throw c}
                        catch(_:Exception){
                            app.diagnostics.record(DiagnosticArea.IMPORT,DiagnosticEvent.DUPLICATE_UNRESOLVED,command.batchId)
                            app.importRuntime.report(command.batchId,"DUPLICATE_DECISION_BLOCKED")
                            blocked=true;break
                        }
                    }
                    if(blocked)break
                    yield();continue
                }
                val drained=coordinator.drain(command.batchId,batchCopy=true,onDuplicate={})
                if(drained==0)break
                yield()
            }
        } finally { observer.cancel() }
    }

    private fun notification(progress: MoveProgress? = null): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(getString(R.string.import_notification_title))
            .setContentText(progress?.label ?: getString(R.string.import_notification_running))
            .setProgress(progress?.total ?: 0, progress?.done ?: 0, progress == null)
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_PROGRESS).setVisibility(Notification.VISIBILITY_SECRET)
            .build()
    }

    private fun ensureForeground() {
        if (foreground) return
        val notification = notification()
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(NOTIFICATION_ID, notification)
        foreground = true
    }

    private fun renewPowerLease() = synchronized(powerLock) {
        if (!closing && ownedRuns.isNotEmpty()) wakeLock.acquire(10 * 60_000L)
    }
    private fun releasePowerLease() = synchronized(powerLock) {
        if (::wakeLock.isInitialized && wakeLock.isHeld) wakeLock.release()
    }
    private fun stopIfIdle() {
        if (ownedRuns.isEmpty()) {
            releasePowerLease()
            if (foreground) { stopForeground(STOP_FOREGROUND_REMOVE); foreground = false }
            stopSelfResult(lastStartId)
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        app.importRuntime.report(app.importRuntime.runs.value.firstOrNull()?.batchId, "FOREGROUND_TIMEOUT")
        closeExecution()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf() // Android35 allows only a few seconds after this callback.
    }
    private fun closeExecution() {
        closing = true
        ownedRuns.forEach { app.importRuntime.finish(it) }
        ownedRuns.clear()
        commands.close()
        scope.cancel()
        releasePowerLease()
    }
    override fun onDestroy() {
        closeExecution()
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        internal const val ACTION_RUN = "com.domenota.arcanum.RUN_IMPORT"
        internal const val EXTRA_BATCH = "import_batch"
        internal const val EXTRA_MODE = "import_start_mode"
        internal const val EXTRA_PERMIT = "import_run_permit"
        private const val CHANNEL = MoveConsentNotice.CHANNEL
        internal const val NOTIFICATION_ID = 2001
    }
}

package com.domenota.arcanum

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Internal adapter: no sticky restart, no exported command, no source deletion. */
class ImportService : Service() {
    private data class Command(val runId: String, val batchId: String)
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
                    if (app.importRuntime.isActive(command.runId)) execute(command)
                } catch (cancelled: CancellationException) {
                    throw cancelled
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
        if (closing || intent?.action != ACTION_RUN || batch == null || permit == null ||
            !app.importPermits.take(batch, permit)) {
            if(batch!=null && batch in app.importRuntime.execution.value.starting)app.importRuntime.report(batch,"IMPORT_START_REJECTED")
            stopIfIdle()
            return START_NOT_STICKY
        }
        var admitted: Command? = null
        try {
            ensureForeground() // Before Room or any provider/private-file access.
            val command = Command(UUID.randomUUID().toString(), batch)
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

    private fun ensureForeground() {
        if (foreground) return
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(getString(R.string.import_notification_title))
            .setContentText(getString(R.string.import_notification_running))
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_PROGRESS).setVisibility(Notification.VISIBILITY_SECRET)
            .build()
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
        internal const val EXTRA_PERMIT = "import_run_permit"
        private const val CHANNEL = "imports"
        internal const val NOTIFICATION_ID = 2001
    }
}

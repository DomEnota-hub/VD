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
import kotlinx.coroutines.*
import java.util.UUID

/** An explicitly started batch owns a scoped process-local permit, not a UI unlock.
 * No sticky replay, no external command, no names/URIs in notifications. */
class ExportService: Service() {
    private val app get()=application as ArcanumApplication
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private val main=Handler(Looper.getMainLooper())
    private var running: String?=null
    private var batch: String?=null
    private var lastStartId=0
    private var foreground=false
    private lateinit var wake: PowerManager.WakeLock

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("exports","Экспорт",NotificationManager.IMPORTANCE_LOW))
        wake=getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
            "Arcanum:Export").apply {setReferenceCounted(false)}
    }
    override fun onStartCommand(intent: Intent?,flags: Int,startId: Int): Int {
        lastStartId=startId
        val id=intent?.getStringExtra(EXTRA_BATCH)
        val token=intent?.getStringExtra(EXTRA_PERMIT)
        if(intent?.action!=ACTION_RUN || id==null || token==null || !app.exportPermits.take(id,token)) {
            stopIfIdle();return START_NOT_STICKY
        }
        if(running!=null || app.exportRuntime.runs.value.isNotEmpty())return START_NOT_STICKY
        val run=UUID.randomUUID().toString()
        try {
            ensureForeground()
            check(app.exportRuntime.register(run,id))
            running=run;batch=id
            wake.acquire(10*60_000L)
            val work=scope.launch {
                val dao=app.catalog.exportDao()
                try {
                    if(!app.exportRuntime.isActive(run))return@launch
                    if(dao.startRunning(id)!=1)return@launch
                    coroutineScope {
                        val renew=launch {
                            while(isActive){delay(5*60_000L);if(app.exportRuntime.isActive(run))wake.acquire(10*60_000L)}
                        }
                        try {
                            val coordinator=ExportCoordinator(app,app.catalog){app.exportRuntime.isActive(run)}
                            coordinator.onProgress={app.exportRuntime.progress(run,it)}
                            while(app.exportRuntime.isActive(run) && dao.batch(id)?.state=="RUNNING") {
                                coordinator.drain(id);yield()
                            }
                        }finally {renew.cancel()}
                    }
                }catch(c: CancellationException){throw c}
                catch(_: Exception){app.exportRuntime.report(id,"EXPORT_SERVICE_FAILED")}
                finally {
                    withContext(NonCancellable){runCatching{dao.pauseRunning(id)}}
                }
            }
            work.invokeOnCompletion {
                app.exportRuntime.finish(run)
                main.post {if(running==run){running=null;batch=null;stopIfIdle()}}
            }
        }catch(_: Exception) {
            app.exportRuntime.finish(run);running=null;batch=null
            app.exportRuntime.report(id,"FOREGROUND_START_DENIED");stopIfIdle()
        }
        return START_NOT_STICKY
    }
    private fun ensureForeground() {
        val open=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val note=Notification.Builder(this,"exports").setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("Арканум").setContentText("Выполняется экспорт")
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_PROGRESS).setVisibility(Notification.VISIBILITY_SECRET).build()
        if(Build.VERSION.SDK_INT>=29)startForeground(2002,note,ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(2002,note)
        foreground=true
    }
    private fun releaseWake() {if(::wake.isInitialized && wake.isHeld)wake.release()}
    private fun stopIfIdle() {
        if(running==null) {
            releaseWake()
            if(foreground){stopForeground(STOP_FOREGROUND_REMOVE);foreground=false}
            stopSelfResult(lastStartId)
        }
    }
    override fun onTimeout(startId: Int,fgsType: Int) {
        batch?.let{app.exportRuntime.requestStop(it);app.exportRuntime.report(it,"FOREGROUND_TIMEOUT")}
        scope.cancel()
        releaseWake();stopForeground(STOP_FOREGROUND_REMOVE);stopSelf()
    }
    override fun onDestroy() {
        batch?.let(app.exportRuntime::requestStop)
        scope.cancel();releaseWake()
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder?=null
    companion object {
        internal const val ACTION_RUN="com.domenota.arcanum.RUN_EXPORT"
        internal const val EXTRA_BATCH="export_batch"
        internal const val EXTRA_PERMIT="export_run_permit"
    }
}

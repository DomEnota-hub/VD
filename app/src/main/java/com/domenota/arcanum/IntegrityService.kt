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
import android.os.SystemClock
import kotlinx.coroutines.*

/** Only an explicitly authorized, fixed selection may run after locking.
 * A restart never silently resumes access. Files are read-only and names never
 * leave the protected catalog. One worker, one decoder, bounded wake leases. */
class IntegrityService:Service() {
    private val app get()=application as ArcanumApplication
    private val runtime get()=app.integrityRuntime
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private val main=Handler(Looper.getMainLooper())
    private var running:String?=null
    private var lastStartId=0
    private lateinit var wake:PowerManager.WakeLock
    private var foreground=false
    override fun onCreate(){
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("integrity","Проверка материалов",NotificationManager.IMPORTANCE_LOW))
        wake=getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
            "Arcanum:Integrity").apply{setReferenceCounted(false)}
    }
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
        lastStartId=startId
        if(intent?.action==ACTION_PAUSE){
            runtime.pause();stopIfIdle();return START_NOT_STICKY
        }
        val token=intent?.getStringExtra(EXTRA_TOKEN)
        if(intent?.action!=ACTION_RUN || token==null){stopIfIdle();return START_NOT_STICKY}
        val (request,resume)=runtime.take(token) ?: run{stopIfIdle();return START_NOT_STICKY}
        running=token
        try{
            ensureForeground()
            wake.acquire(10*60_000L)
            val work=scope.launch{
                var message:String?=null
                try{
                    coroutineScope{
                        val renew=launch{
                            while(isActive){delay(5*60_000L);if(runtime.allowed(token))wake.acquire(10*60_000L)}
                        }
                        try{scan(request,resume,token)}finally{renew.cancel()}
                    }
                    message="Проверка завершена"
                }catch(c:CancellationException){throw c}
                catch(_:Exception){message="Проверка прервана. Можно продолжить."}
                finally{runtime.finish(token,message)}
            }
            work.invokeOnCompletion{
                runtime.finish(token)
                main.post{if(running==token){running=null;stopIfIdle()}}
            }
        }catch(_:Exception){
            runtime.finish(token,"Не удалось запустить фоновую проверку")
            running=null;stopIfIdle()
        }
        return START_NOT_STICKY
    }
    private suspend fun scan(request:IntegrityPlan,resume:Boolean,token:String){
        val store=IntegrityStore(app)
        val power=getSystemService(PowerManager::class.java)
        var lastThermalCheck=0L
        fun gate(){
            if(!runtime.allowed(token))throw CancellationException("Integrity paused")
            val now=SystemClock.elapsedRealtime()
            if(now-lastThermalCheck>=1000L){
                lastThermalCheck=now
                if(Build.VERSION.SDK_INT>=29 && power.currentThermalStatus>=PowerManager.THERMAL_STATUS_SEVERE){
                    runtime.pause("Пауза: высокая температура устройства")
                    throw CancellationException("Thermal")
                }
                if(app.importRuntime.runs.value.isNotEmpty() || app.exportRuntime.runs.value.isNotEmpty()){
                    runtime.pause("Пауза: перенос материалов")
                    throw CancellationException("Transfer")
                }
            }
        }
        // Save the request before reading any media. Resume must match its exact durable plan.
        var plan=if(resume)requireNotNull(store.plan()).also{check(it==request)}
            else request.also{store.begin(it)}
        runtime.progress(token,plan,0,true)
        gate()
        val dao=app.catalog.mediaDao()
        val scanner=VideoIntegrityScanner(app)
        while(plan.remaining.isNotEmpty()){
            currentCoroutineContext().ensureActive();gate()
            val id=plan.remaining.first()
            val row=dao.integrityCandidate(id)
            var result:IntegrityResult?=null
            if(row!=null){
                gate()
                val saved=store.result(id)
                val stamp=scanner.stamp(row)
                result=if(!plan.force && stamp!=null && saved!=null &&
                    saved.matches(row,stamp) && saved.covers(plan.level) &&
                    saved.status!=IntegrityStatus.REVIEW)saved
                    else scanner.check(row,plan.level,::gate){p->runtime.progress(token,plan,p)}
                gate()
                val current=dao.integrityCandidate(id)
                if(current==null || !requireNotNull(result).matches(current))result=null
            }
            currentCoroutineContext().ensureActive();gate()
            plan=store.complete(plan,id,result)
            runtime.progress(token,plan,0,true)
            yield()
        }
    }
    private fun ensureForeground(){
        val open=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val pause=PendingIntent.getService(this,2003,Intent(this,IntegrityService::class.java).setAction(ACTION_PAUSE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val note=Notification.Builder(this,"integrity").setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("Арканум").setContentText("Выполняется проверка материалов")
            .setContentIntent(open).addAction(Notification.Action.Builder(android.R.drawable.ic_media_pause,"Пауза",pause).build())
            .setOnlyAlertOnce(true).setOngoing(true).setCategory(Notification.CATEGORY_PROGRESS)
            .setVisibility(Notification.VISIBILITY_SECRET).build()
        if(Build.VERSION.SDK_INT>=29)startForeground(2003,note,ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(2003,note)
        foreground=true
    }
    private fun releaseWake(){if(::wake.isInitialized && wake.isHeld)wake.release()}
    private fun stopIfIdle(){
        if(running==null){releaseWake();if(foreground){stopForeground(STOP_FOREGROUND_REMOVE);foreground=false};stopSelfResult(lastStartId)}
    }
    override fun onTimeout(startId:Int,fgsType:Int){
        runtime.pause("Пауза: системный лимит фоновой работы")
        scope.cancel();releaseWake();stopForeground(STOP_FOREGROUND_REMOVE);stopSelf()
    }
    override fun onDestroy(){
        if(running!=null)runtime.pause()
        scope.cancel();releaseWake();super.onDestroy()
    }
    override fun onBind(intent:Intent?):IBinder?=null
    companion object{
        internal const val ACTION_RUN="com.domenota.arcanum.RUN_INTEGRITY"
        internal const val ACTION_PAUSE="com.domenota.arcanum.PAUSE_INTEGRITY"
        internal const val EXTRA_TOKEN="integrity_start_token"
    }
}

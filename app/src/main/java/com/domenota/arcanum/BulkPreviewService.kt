package com.domenota.arcanum

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.domenota.arcanum.database.CatalogDatabase
import com.domenota.arcanum.database.MediaEntity
import com.domenota.arcanum.database.requireCatalogAccess
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class BulkPreviewProgress(val total: Int = 0, val ready: Int = 0, val errors: Int = 0)
internal data class BulkPreviewState(
    val starting: Boolean = false,
    val running: Boolean = false,
    val progress: BulkPreviewProgress? = null,
    val message: String? = null,
)

/** The visible catalog grants one start. The admitted run has no Activity or UI access. */
internal class BulkPreviewRuntime(now: () -> Long = android.os.SystemClock::elapsedRealtime) {
    private val permits = ImportRunPermits({ true }, now)
    private var active: String? = null
    private var pending: String? = null
    private val mutable = MutableStateFlow(BulkPreviewState())
    val state = mutable.asStateFlow()

    @Synchronized fun issue(authorized: () -> Boolean): String? {
        if (!authorized() || active != null || mutable.value.starting) return null
        val token = permits.issue(KEY) ?: return null
        pending = token
        mutable.value = BulkPreviewState(starting = true)
        return token
    }

    @Synchronized fun take(token: String): Boolean {
        if (!permits.take(KEY, token) || active != null) return false
        pending = null
        active = token
        mutable.value = BulkPreviewState(running = true)
        return true
    }

    @Synchronized fun startFailed(token: String) {
        if (pending != token) return
        pending = null
        permits.revokeBatch(KEY)
        mutable.value = BulkPreviewState(message = "Не удалось запустить фоновую подготовку")
    }

    @Synchronized fun update(token: String, progress: BulkPreviewProgress) {
        if (active == token) mutable.value = mutable.value.copy(progress = progress)
    }

    @Synchronized fun finish(token: String, message: String) {
        if (active != token) return
        active = null
        mutable.value = mutable.value.copy(running = false, message = message)
    }

    private companion object { const val KEY = "video_previews" }
}

internal suspend fun scanPreviews(catalog: CatalogDatabase, authorized: () -> Boolean, visit: suspend (MediaEntity) -> Unit) {
    var after: String? = null
    while (true) {
        requireCatalogAccess(authorized)
        val rows = catalog.mediaDao().previewCandidates(after)
        if (rows.isEmpty()) return
        for (row in rows) {
            currentCoroutineContext().ensureActive()
            requireCatalogAccess(authorized)
            visit(row)
        }
        after = rows.last().id
    }
}

internal suspend fun previewProgress(context: Context, catalog: CatalogDatabase, authorized: () -> Boolean): BulkPreviewProgress {
    var total = 0
    var ready = 0
    scanPreviews(catalog, authorized) { row ->
        total++
        if (VideoPreviewStore.prepared(context, row, authorized)) ready++
    }
    return BulkPreviewProgress(total, ready)
}

class BulkPreviewService : Service() {
    private val app get() = application as ArcanumApplication
    private val runtime get() = app.bulkPreviewRuntime
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var token: String? = null
    private var work: Job? = null
    private var lastStartId = 0
    private var interruption = "Подготовка приостановлена"
    private val notifications get() = getSystemService(NotificationManager::class.java)
    private val power get() = getSystemService(PowerManager::class.java)

    override fun onCreate() {
        super.onCreate()
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, "Подготовка видеопревью", NotificationManager.IMPORTANCE_LOW))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        if (intent?.action == ACTION_PAUSE) {
            work?.cancel()
            if (token == null) stopSelfResult(lastStartId)
            return START_NOT_STICKY
        }
        val request = intent?.getStringExtra(EXTRA_TOKEN)
        if (intent?.action != ACTION_RUN || request == null || !runtime.take(request)) {
            if (token == null) {
                if (request != null) runtime.startFailed(request)
                stopSelfResult(lastStartId)
            }
            return START_NOT_STICKY
        }
        token = request
        try {
            val notification = notification(null)
            when {
                Build.VERSION.SDK_INT >= 35 -> startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING)
                Build.VERSION.SDK_INT >= 29 -> startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                else -> startForeground(NOTIFICATION_ID, notification)
            }
            work = scope.launch {
                var message = "Не удалось завершить подготовку"
                val wake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Arcanum:BulkPreview").apply { setReferenceCounted(false) }
                try {
                    wake.acquire(10 * 60_000L)
                    message = coroutineScope {
                        val renew = launch { while (isActive) { delay(5 * 60_000L); wake.acquire(10 * 60_000L) } }
                        try { withContext(Dispatchers.IO) { generate(request) } }
                        finally { renew.cancel() }
                    }
                } catch (c: CancellationException) {
                    message = interruption
                    throw c
                } catch (_: Exception) {
                    // An authorized fresh start can reuse the already published previews.
                } finally {
                    if (wake.isHeld) wake.release()
                    finish(request, message)
                }
            }
        } catch (_: Exception) {
            finish(request, "Не удалось запустить фоновую подготовку")
        }
        return START_NOT_STICKY
    }

    private fun powerLimited(): Boolean = power.isPowerSaveMode ||
        (Build.VERSION.SDK_INT >= 29 && power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE)

    private suspend fun generate(request: String): String {
        val job = requireNotNull(currentCoroutineContext()[Job])
        val allowed = { job.isActive }
        var current = previewProgress(app, app.catalog, allowed)
        fun publish(progress: BulkPreviewProgress) {
            runtime.update(request, progress)
        }
        publish(current)
        var lastNotification = 0L
        try {
            scanPreviews(app.catalog, allowed) { row ->
                if (VideoPreviewStore.prepared(app, row, allowed)) return@scanPreviews
                if (powerLimited()) throw PreviewPaused("Пауза: энергосбережение или нагрев")
                try {
                    VideoPreviewStore.prepare(app, app.catalog, row, { allowed() && !powerLimited() }, persistent = true)
                    current = current.copy(ready = (current.ready + 1).coerceAtMost(current.total))
                } catch (_: TimeoutCancellationException) {
                    current = current.copy(errors = current.errors + 1)
                } catch (c: CancellationException) {
                    throw c
                } catch (e: VideoPreviewPreparationFailure) {
                    if (powerLimited()) throw PreviewPaused("Пауза: энергосбережение или нагрев")
                    when (e.stage) {
                        VideoPreviewStage.SPACE -> throw PreviewPaused("Пауза: недостаточно свободного места")
                        VideoPreviewStage.TRANSFER -> throw PreviewPaused("Пауза: выполняется перенос файлов")
                        else -> current = current.copy(errors = current.errors + 1)
                    }
                }
                publish(current)
                val now = android.os.SystemClock.elapsedRealtime()
                if (now - lastNotification >= 1_000) {
                    lastNotification = now
                    notifications.notify(NOTIFICATION_ID, notification(current))
                }
            }
        } catch (e: PreviewPaused) {
            return e.message.orEmpty()
        }
        val summary = previewProgress(app, app.catalog, allowed).copy(errors = current.errors)
        publish(summary)
        return when {
            summary.errors > 0 -> "Не удалось подготовить: ${summary.errors}"
            summary.ready == summary.total -> "Подготовка завершена"
            else -> "Есть неподготовленные видео"
        }
    }

    private fun notification(progress: BulkPreviewProgress?): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val pause = PendingIntent.getService(this, NOTIFICATION_ID,
            Intent(this, BulkPreviewService::class.java).setAction(ACTION_PAUSE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("Арканум")
            .setContentText(progress?.let { "Видеопревью: ${it.ready} из ${it.total}" } ?: "Проверка видеопревью")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(android.R.drawable.ic_media_pause, "Пауза", pause).build())
            .setProgress(progress?.total ?: 0, progress?.ready ?: 0, progress == null)
            .setOnlyAlertOnce(true).setOngoing(true).setCategory(Notification.CATEGORY_PROGRESS)
            .setVisibility(Notification.VISIBILITY_SECRET).build()
    }

    private fun finish(request: String, message: String) {
        runtime.finish(request, message)
        if (token != request) return
        token = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelfResult(lastStartId)
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        interruption = "Пауза: системный лимит фоновой работы"
        work?.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        token?.let { runtime.finish(it, interruption) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private class PreviewPaused(message: String) : Exception(message)

    companion object {
        private const val CHANNEL = "bulk_video_previews"
        private const val NOTIFICATION_ID = 2004
        private const val ACTION_RUN = "com.domenota.arcanum.RUN_BULK_PREVIEW"
        private const val ACTION_PAUSE = "com.domenota.arcanum.PAUSE_BULK_PREVIEW"
        private const val EXTRA_TOKEN = "preview_start_token"

        internal fun start(context: Context, runtime: BulkPreviewRuntime, authorized: () -> Boolean) {
            val token = runtime.issue(authorized) ?: return
            try {
                ContextCompat.startForegroundService(context,
                    Intent(context, BulkPreviewService::class.java).setAction(ACTION_RUN).putExtra(EXTRA_TOKEN, token))
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ runtime.startFailed(token) }, 60_000L)
            } catch (_: Exception) {
                runtime.startFailed(token)
            }
        }

        internal fun pause(context: Context) {
            context.startService(Intent(context, BulkPreviewService::class.java).setAction(ACTION_PAUSE))
        }
    }
}

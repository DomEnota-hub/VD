package com.domenota.arcanum

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.util.UUID

/** A notification can request authorized navigation only; it carries no URI grant or proof. */
internal object MoveConsentNotice {
    private const val ACTION = "com.domenota.arcanum.OPEN_PENDING_MOVE"
    private const val BATCH = "pending_move_batch"
    internal const val ID = 2010
    internal const val CHANNEL = "imports"

    fun batchFrom(intent: Intent?): String? {
        if (intent?.action != ACTION) return null
        val raw = intent.getStringExtra(BATCH) ?: return null
        if (raw.length != 36) return null
        return try { UUID.fromString(raw).toString().takeIf { it == raw } }
            catch (_: IllegalArgumentException) { null }
    }

    fun show(context: Context, batch: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return
        val openIntent = Intent(context, MainActivity::class.java).setAction(ACTION).putExtra(BATCH, batch)
        val open = PendingIntent.getActivity(context, ID, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        manager.createNotificationChannel(NotificationChannel(CHANNEL,
            context.getString(R.string.import_notification_channel), NotificationManager.IMPORTANCE_LOW))
        manager.notify(ID, Notification.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText("Откройте приложение, чтобы подтвердить действие")
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_SECRET)
            .build())
    }

    fun cancel(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(ID)
    }
}

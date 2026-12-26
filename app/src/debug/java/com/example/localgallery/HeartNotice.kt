package com.example.localgallery

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat

internal object HeartNotice {
    const val ID = 4207
    private const val CHANNEL = "heart_scan"

    fun allowed(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED) return false
        val manager = context.getSystemService(NotificationManager::class.java)
        return manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun build(context: Context, model: TrialModel, feed: HeartFeed, token: String): Notification {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "心动扫描进度", NotificationManager.IMPORTANCE_LOW)
                    .apply { setShowBadge(false) }
            )
        }
        val total = feed.hearts + feed.candidates
        val done = (feed.readyHearts + feed.readyCandidates + feed.failed).coerceIn(0, total)
        val name = if (model == TrialModel.DINO) "DINOv2" else "WD"
        val stage = when {
            feed.error != null -> "扫描中断"
            feed.paused -> "已暂停"
            feed.running -> feed.stage.ifBlank { "正在扫描" }
            else -> "扫描完成"
        }
        val details = buildList {
            feed.error?.let { add(it) }
            if (total > 0) add("$done / $total 张")
            if (feed.reused > 0) add("复用 ${feed.reused} 张")
            if (feed.failed > 0) add("跳过 ${feed.failed} 张")
            if (feed.running) feed.estimateSeconds?.let { add("预计还需${duration(it)}") }
            if (isEmpty()) add("心动模式")
        }.joinToString(" · ")
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_heart_scan)
            .setColor(0xffe03643.toInt())
            .setContentTitle("$name · $stage")
            .setContentText(details)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setOnlyAlertOnce(true)
            .setOngoing(feed.running)
            .setAutoCancel(!feed.running)
            .setShowWhen(false)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (feed.error != null) builder.setStyle(NotificationCompat.BigTextStyle().bigText(details))
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            builder.setContentIntent(PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE))
        }
        if (feed.error == null && (feed.running || feed.paused)) {
            builder.setProgress(total, done, feed.running && total == 0)
            val action = if (feed.running) HeartScanService.PAUSE else HeartScanService.RESUME
            // PendingIntent identity ignores extras. A previous run must keep its own token.
            val intent = HeartScanService.command(context, action, model, token).apply {
                data = Uri.Builder().scheme("pichub").authority("heart-scan")
                    .appendPath(token).appendPath(model.name).appendPath(action).build()
            }
            val pending = if (feed.running)
                PendingIntent.getService(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
            else PendingIntent.getForegroundService(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
            builder.addAction(0, if (feed.running) "暂停" else "继续", pending)
        }
        return builder.build()
    }

    private fun duration(seconds: Long) = when {
        seconds >= 3600 -> "${seconds / 3600} 小时 ${seconds / 60 % 60} 分钟"
        seconds >= 60 -> "${seconds / 60} 分钟"
        else -> "${seconds.coerceAtLeast(1)} 秒"
    }
}

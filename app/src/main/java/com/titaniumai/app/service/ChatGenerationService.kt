package com.titaniumai.app.service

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
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.titaniumai.app.MainActivity
import com.titaniumai.app.R

/**
 * Lightweight ForegroundService that keeps long-running reasoning and research turns
 * alive when the app moves to the background.
 */
class ChatGenerationService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val activeCount = intent?.getIntExtra(EXTRA_ACTIVE_COUNT, 1) ?: 1
        if (activeCount <= 0) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        ensureChannel()
        val notification = buildNotification(activeCount)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }.getOrNull()
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Arka Plan Yanıt Üretimi",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Uzun analiz ve araştırma turlarında oturumu canlı tutar."
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(activeCount: Int): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val contentText = if (activeCount == 1) {
            "Yanıt arka planda üretiliyor..."
        } else {
            "$activeCount oturumda yanıt üretiliyor..."
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Titanium AI")
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setProgress(0, 0, true)
            .setContentIntent(pendingIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "titanium_generation_channel"
        private const val NOTIFICATION_ID = 4102
        private const val EXTRA_ACTIVE_COUNT = "active_count"

        fun updateActiveCount(context: Context, activeCount: Int) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, ChatGenerationService::class.java).apply {
                putExtra(EXTRA_ACTIVE_COUNT, activeCount)
            }
            if (activeCount > 0) {
                runCatching { ContextCompat.startForegroundService(appCtx, intent) }.getOrNull()
            } else {
                runCatching { appCtx.stopService(intent) }.getOrNull()
            }
        }
    }
}

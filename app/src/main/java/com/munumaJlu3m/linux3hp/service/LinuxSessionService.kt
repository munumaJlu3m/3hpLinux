package com.munumaJlu3m.linux3hp.service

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
import com.munumaJlu3m.linux3hp.MainActivity
import com.munumaJlu3m.linux3hp.R
import com.munumaJlu3m.linux3hp.core.SettingsStore
import com.munumaJlu3m.linux3hp.core.withAppLanguage

class LinuxSessionService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val distroName = intent?.getStringExtra(EXTRA_DISTRO_NAME) ?: "Linux"
        ensureChannel()
        val notification = buildNotification(distroName)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        return START_STICKY
    }

    private fun localizedContext(): Context =
        withAppLanguage(SettingsStore(this).loadSettings().language)

    private fun ensureChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                localizedContext().getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            )
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(distroName: String): Notification {
        val resCtx = localizedContext()
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingLaunch = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, LinuxSessionService::class.java).apply {
            action = ACTION_STOP
        }
        val pendingStop = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("3hpLinux")
            .setContentText(distroName)
            .setSmallIcon(R.drawable.ic_stat_linux)
            .setContentIntent(pendingLaunch)
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(
                    null,
                    resCtx.getString(R.string.action_stop),
                    pendingStop
                ).build()
            )
            .build()
    }

    companion object {
        const val CHANNEL_ID = "3hplinux_session"
        const val NOTIFICATION_ID = 301
        const val EXTRA_DISTRO_NAME = "distro_name"
        const val ACTION_STOP = "com.munumaJlu3m.linux3hp.ACTION_STOP_SESSION"

        fun start(context: Context, distroName: String) {
            val intent = Intent(context, LinuxSessionService::class.java)
                .putExtra(EXTRA_DISTRO_NAME, distroName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, LinuxSessionService::class.java))
        }
    }
}

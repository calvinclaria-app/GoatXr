package com.example.host

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R

/**
 * Visible foreground service for Goat Host Mode.
 * Always shows a persistent notification with an explicit Stop Hosting action.
 */
class GoatHostService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            GoatHostEngine.stop()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        ensureChannel()
        val startResult = GoatHostEngine.start()
        val endpoint = startResult.getOrNull() ?: "Hata"
        startForeground(NOTIFICATION_ID, buildNotification(endpoint, startResult.isSuccess))
        if (startResult.isFailure) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        GoatHostEngine.stop()
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Goat Host Mode",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Aktif yerel yetkilendirilmiş proxy sunucu durumu"
            }
            mgr.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(endpoint: String, running: Boolean): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, GoatHostService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(if (running) "Goat Host Aktif" else "Goat Host Başlatılamadı")
            .setContentText(if (running) "Yerel uç nokta: $endpoint • Kimlik doğrulama açık" else "Ayrıntılar için uygulamayı açın")
            .setOngoing(running)
            .setContentIntent(openIntent)
            .addAction(0, "Sunucuyu Durdur", stopIntent)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "goatxr_host_mode"
        const val NOTIFICATION_ID = 4160
        const val ACTION_START = "com.example.host.ACTION_START"
        const val ACTION_STOP = "com.example.host.ACTION_STOP"

        fun start(context: Context) {
            val intent = Intent(context, GoatHostService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, GoatHostService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }
    }
}

/**
 * Explicit opt-in boot receiver for "Telefon yeniden başlatıldığında sunucuyu başlat."
 * Disabled by default; never restarts an unauthorized host service.
 */
class GoatHostBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean(KEY_AUTO_START_BOOT, false)
        val consented = prefs.getBoolean(KEY_CONSENT_ACCEPTED, false)
        if (!enabled || !consented) return
        GoatHostEngine.updateConfig { it.copy(autoStartOnBoot = true, consentAccepted = true) }
        runCatching { GoatHostService.start(context) }
    }

    companion object {
        private const val PREFS_NAME = "goat_host_boot_prefs"
        private const val KEY_AUTO_START_BOOT = "auto_start_boot"
        private const val KEY_CONSENT_ACCEPTED = "consent_accepted"

        fun persistOptIn(context: Context, autoStart: Boolean, consentAccepted: Boolean) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_AUTO_START_BOOT, autoStart)
                .putBoolean(KEY_CONSENT_ACCEPTED, consentAccepted)
                .apply()
        }
    }
}

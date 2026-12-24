package com.example.vpn

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.PreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * GoatXR Melissa V32 — Opt-in Boot Reminder Receiver.
 *
 * Strictly complies with Android VpnService and background-launch rules:
 * - Default OFF (gated by [com.example.data.local.UserPreferencesSnapshot.bootAutoStartEnabled]).
 * - Never bypasses [VpnService.prepare] consent.
 * - Never silently launches a foreground VPN without user consent; when consent is missing
 *   or user tap is required on modern Android, posts an actionable notification to open GoatXR Melissa.
 */
class GoatVpnBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_LOCKED_BOOT_COMPLETED) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = PreferencesRepository(context).preferencesFlow.first()
                if (!prefs.bootAutoStartEnabled) return@launch
                if (prefs.activeProfileId.isNullOrBlank()) return@launch

                val needsConsent = runCatching { VpnService.prepare(context) != null }.getOrDefault(true)
                postReconnectReminderNotification(context, needsConsent)
            } catch (_: Throwable) {
                // Fail silently and safely; never crash boot broadcast
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun postReconnectReminderNotification(context: Context, needsConsent: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "GoatXR Melissa Yeniden Bağlantı",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "İsteğe bağlı açılış sonrası VPN yeniden bağlantı hatırlatıcısı"
            }
            nm.createNotificationChannel(channel)
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_FROM_BOOT_REMINDER, true)
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        val pendingIntent = PendingIntent.getActivity(context, 4201, openIntent, piFlags)

        val bodyText = if (needsConsent) {
            "VPN izni yenilenmeli. Bağlanmak için GoatXR Melissa'yı açın."
        } else {
            "Kaydedilmiş profiliniz hazır. Güvenli tüneli başlatmak için dokunun."
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("GoatXR Melissa")
            .setContentText(bodyText)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val CHANNEL_ID = "goatxr_melissa_boot_reminder"
        const val NOTIFICATION_ID = 4201
        const val EXTRA_FROM_BOOT_REMINDER = "extra_from_boot_reminder"
    }
}

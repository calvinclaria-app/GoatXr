package com.example.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.i18n.GoatStrings
import com.example.ui.components.CountryFlagUtils
import java.util.Locale

data class VpnNotificationSnapshot(
    val title: String = "GOATXR VPN",
    val stateLabel: String = "",
    val countryCode: String = "",
    val countryName: String = "",
    val cityName: String = "",
    val exitIp: String = "",
    val protocolLabel: String = "",
    val connectedSinceMs: Long = 0L,
    val downloadBytesPerSec: Long = 0L,
    val uploadBytesPerSec: Long = 0L,
    val latencyMs: Int? = null,
    val isConnected: Boolean = false
)

/**
 * V28 Privacy-minimal Android VPN Notification builder.
 *
 * Strict privacy guarantees:
 * - Displays ONLY the ISO-2 country code (e.g., "DE", "NL", or "--" fallback — NEVER "UN").
 * - Displays NO exit IP, NO local IP, NO city, NO full country name, NO server host/port,
 *   NO protocol, NO ping/latency, NO throughput speed, and NO expanded BigTextStyle.
 * - Provides ONLY a single circular disconnect/stop action (PendingIntent.FLAG_IMMUTABLE).
 * - Uses VISIBILITY_PRIVATE with a generic lock-screen publicVersion ("GOATXR VPN").
 */
object VpnNotificationBuilder {
    const val CHANNEL_ID = "goatxr_vpn_channel"
    const val NOTIFICATION_ID = 4102

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.vpn_notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.vpn_notification_channel_desc)
                setShowBadge(false)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            }
            manager.createNotificationChannel(channel)
        }
    }

    /**
     * Privacy-minimal header: strictly "GOATXR VPN • ISO2" (or "GOATXR VPN • --" when unknown/UN).
     * Never exposes city name, full country name, exit IP, host, port, or protocol.
     */
    fun formatCountryHeader(snapshot: VpnNotificationSnapshot): String {
        val validIso = CountryFlagUtils.normalizeIsoCode(snapshot.countryCode)?.uppercase(Locale.US)
        return "GOATXR VPN • ${validIso ?: "--"}"
    }

    /**
     * Utility kept for in-app telemetry formatting (NOT placed in the system VPN notification).
     */
    fun formatMbps(bytesPerSec: Long): String {
        val mbps = (bytesPerSec.coerceAtLeast(0L) * 8.0) / 1_000_000.0
        return String.format(Locale.US, "%.1f Mbps", mbps)
    }

    fun build(
        context: Context,
        snapshot: VpnNotificationSnapshot,
        strings: GoatStrings,
        disconnectAction: String
    ): Notification {
        ensureChannel(context)

        val openIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("open_tab", "HOME")
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val disconnectIntent = PendingIntent.getService(
            context,
            1,
            Intent(context, GoatXrVpnService::class.java).apply { action = disconnectAction },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val validIso = CountryFlagUtils.normalizeIsoCode(snapshot.countryCode)?.uppercase(Locale.US)
        val isoDisplay = validIso ?: "--"
        val headerTitle = formatCountryHeader(snapshot)

        val publicVersion = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("GOATXR VPN")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setLargeIcon(renderCountryBadgeBitmap(validIso, snapshot.isConnected))
            .setColor(if (snapshot.isConnected) Color.parseColor("#00D4FF") else Color.parseColor("#1D3557"))
            .setColorized(false)
            .setContentTitle(headerTitle)
            .setContentText(isoDisplay)
            .setContentIntent(openIntent)
            .setPublicVersion(publicVersion)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setUsesChronometer(false)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(
                NotificationCompat.Action.Builder(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    strings.btnDisconnect,
                    disconnectIntent
                ).build()
            )

        return builder.build()
    }

    /**
     * Renders a crisp 128x128 rounded badge featuring GoatXr navy/cyan gradient and ISO-2 country code.
     * Never renders "UN" — shows "GX" brand emblem when country is unknown/unverified.
     */
    private fun renderCountryBadgeBitmap(isoCode: String?, isConnected: Boolean): Bitmap {
        val size = 128
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val rect = RectF(4f, 4f, size - 4f, size - 4f)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, size.toFloat(), size.toFloat(),
                if (isConnected) Color.parseColor("#0B1B2E") else Color.parseColor("#101826"),
                if (isConnected) Color.parseColor("#0E4A5C") else Color.parseColor("#1C2536"),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(rect, 28f, 28f, bgPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f
            color = if (isConnected) Color.parseColor("#00E5FF") else Color.parseColor("#475B72")
        }
        canvas.drawRoundRect(rect, 28f, 28f, borderPaint)

        // Status corner dot
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isConnected) Color.parseColor("#10B981") else Color.parseColor("#F59E0B")
        }
        canvas.drawCircle(size - 24f, 24f, 10f, dotPaint)

        val label = isoCode ?: "GX"
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = if (label.length == 2) 48f else 42f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val fm = textPaint.fontMetrics
        val baseline = (size / 2f) - (fm.ascent + fm.descent) / 2f + 4f
        canvas.drawText(label, size / 2f, baseline, textPaint)
        return bmp
    }
}

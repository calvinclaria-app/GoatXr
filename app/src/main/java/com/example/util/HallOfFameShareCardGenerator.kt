package com.example.util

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
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.repository.AchievementTierState
import com.example.data.repository.HallOfFameCatalog
import com.example.i18n.AppLanguage
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ShareCardAspect(val widthPx: Int, val heightPx: Int, val tag: String) {
    PORTRAIT_9_16(1080, 1920, "9_16"),
    SQUARE_1_1(1080, 1080, "1_1")
}

data class HallOfFameSharePayload(
    val aspect: ShareCardAspect,
    val tierTitle: String,
    val verifiedDurationText: String,
    val verifiedSessionsCount: Int,
    val unlockDateText: String,
    val nickname: String
)

object HallOfFameShareCardGenerator {

    fun sanitizeNickname(raw: String): String {
        return raw.trim()
            .replace(Regex("[\\u0000-\\u001F]"), "")
            .replace(Regex("\\b\\d{1,3}(?:\\.\\d{1,3}){3}\\b"), "")
            .take(28)
    }

    fun buildPrivacySafePayload(
        aspect: ShareCardAspect,
        tier: AchievementTierState?,
        totalVerifiedSeconds: Long,
        verifiedSessionCount: Int,
        useNeutralLabels: Boolean,
        nickname: String,
        language: AppLanguage
    ): HallOfFameSharePayload {
        val title = tier?.spec?.resolveDisplayTitle(useNeutralLabels, language)
            ?: if (language == AppLanguage.TR) "GoatXr Onur Tablosu" else "GoatXr Hall of Fame"
        val dateMs = tier?.unlockedAtMs ?: System.currentTimeMillis()
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return HallOfFameSharePayload(
            aspect = aspect,
            tierTitle = title,
            verifiedDurationText = HallOfFameCatalog.formatDurationHoursMinutes(totalVerifiedSeconds, language),
            verifiedSessionsCount = verifiedSessionCount,
            unlockDateText = fmt.format(Date(dateMs)),
            nickname = sanitizeNickname(nickname)
        )
    }

    fun renderPngFile(context: Context, payload: HallOfFameSharePayload): File {
        val dir = File(context.cacheDir, "hall_of_fame_shares").apply { mkdirs() }
        val file = File(dir, "goatxr_hof_${payload.aspect.tag}_${System.currentTimeMillis()}.png")

        val w = payload.aspect.widthPx
        val h = payload.aspect.heightPx
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(0xFF050B18.toInt(), 0xFF0B1733.toInt(), 0xFF13224A.toInt()),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 6f
            color = 0xFF22D3EE.toInt()
        }
        val margin = 56f
        canvas.drawRoundRect(
            RectF(margin, margin, w - margin, h - margin),
            48f,
            48f,
            borderPaint
        )

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF22D3EE.toInt()
            textSize = 68f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("GoatXr", w / 2f, h * 0.19f, brandPaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF94A3B8.toInt()
            textSize = 34f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("HALL OF FAME", w / 2f, h * 0.245f, subPaint)

        // Emblem circle
        val emblemY = h * 0.43f
        val emblemPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x3322D3EE
            style = Paint.Style.FILL
        }
        canvas.drawCircle(w / 2f, emblemY, 150f, emblemPaint)
        canvas.drawCircle(w / 2f, emblemY, 150f, borderPaint)

        val tierPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 62f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(payload.tierTitle, w / 2f, h * 0.61f, tierPaint)

        val metricPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF2DD4BF.toInt()
            textSize = 48f
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(payload.verifiedDurationText, w / 2f, h * 0.69f, metricPaint)

        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFCBD5E1.toInt()
            textSize = 32f
            textAlign = Paint.Align.CENTER
        }
        val nickLine = if (payload.nickname.isNotBlank()) "${payload.nickname} • " else ""
        canvas.drawText(
            "${nickLine}${payload.verifiedSessionsCount} verified sessions • ${payload.unlockDateText}",
            w / 2f,
            h * 0.77f,
            metaPaint
        )

        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF64748B.toInt()
            textSize = 26f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("Your Network. Your Rules. • Privacy-Safe Badge", w / 2f, h * 0.89f, footerPaint)

        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 96, out)
        }
        bmp.recycle()
        return file
    }

    fun getShareUri(context: Context, pngFile: File): Uri {
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            pngFile
        )
    }

    fun buildShareIntent(context: Context, pngFile: File, tierTitle: String): Intent {
        val uri = getShareUri(context, pngFile)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "GoatXr — $tierTitle")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(shareIntent, "GoatXr Hall of Fame").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}

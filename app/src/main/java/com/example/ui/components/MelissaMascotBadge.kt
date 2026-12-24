package com.example.ui.components

import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.model.ConnectionState
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.LocalGoatTokens

/**
 * Lightweight, friendly, PG-13 compliant GoatXR Melissa mascot states.
 * Strictly zero tobacco, cigarettes, vaping, alcohol, drug, or adult imagery.
 */
enum class MelissaMascotMood(val labelTr: String, val labelEn: String) {
    CONNECTED("Korunuyor • Gözlüklü Mutlu Keçi", "Connected • Happy sunglasses goat"),
    RECONNECTING("Bağlantı Kuruluyor • Umutlu Keçi", "Reconnecting • Hopeful goat"),
    DISCONNECTED("Hazır • Sakin Keçi", "Ready • Calm goat"),
    ERROR("Dikkat • Endişeli Keçi", "Alert • Concerned goat");

    companion object {
        fun fromConnectionState(state: ConnectionState): MelissaMascotMood = when {
            state == ConnectionState.CONNECTED -> CONNECTED
            state.isInProgress || state == ConnectionState.SCANNING -> RECONNECTING
            state.isFailure -> ERROR
            else -> DISCONNECTED
        }
    }
}

/**
 * Renders the lightweight vector GoatXR Melissa mascot.
 * - CONNECTED: Happy smiling goat wearing cool sunglasses (brief entrance settle).
 * - RECONNECTING / CONNECTING: Hopeful praying goat (gentle low-CPU pulse, pauses in background).
 * - DISCONNECTED: Calm neutral goat.
 * - ERROR: Concerned, non-frightening goat.
 * - Strictly respects system animator duration scale and animationsEnabled preference.
 */
@Composable
fun MelissaMascotBadge(
    connectionState: ConnectionState,
    animationsEnabled: Boolean = true,
    isTurkish: Boolean = true,
    size: Dp = 68.dp,
    modifier: Modifier = Modifier
) {
    val mood = remember(connectionState) { MelissaMascotMood.fromConnectionState(connectionState) }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isForeground by remember { mutableStateOf(true) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isForeground = event.targetState.isAtLeast(Lifecycle.State.STARTED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val systemReducedMotion = remember(context) {
        runCatching {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
            scale == 0f
        }.getOrDefault(false)
    }
    val allowMotion = animationsEnabled && !systemReducedMotion && isForeground

    val accent = when (mood) {
        MelissaMascotMood.CONNECTED -> EmeraldSafe
        MelissaMascotMood.RECONNECTING -> CyanElectric
        MelissaMascotMood.ERROR -> AmberWarn
        MelissaMascotMood.DISCONNECTED -> CyanElectric.copy(alpha = 0.55f)
    }

    // One-shot settle scale for CONNECTED
    val connectedScale by animateFloatAsState(
        targetValue = if (mood == MelissaMascotMood.CONNECTED) 1.0f else 0.96f,
        animationSpec = if (allowMotion) tween(durationMillis = 260, easing = FastOutSlowInEasing) else tween(0),
        label = "mascotSettle"
    )

    // Gentle low-rate breathing pulse only while actively RECONNECTING in foreground
    val pulseOffset = if (allowMotion && mood == MelissaMascotMood.RECONNECTING) {
        val transition = rememberInfiniteTransition(label = "mascotHope")
        val y by transition.animateFloat(
            initialValue = -2.5f,
            targetValue = 2.5f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "mascotBob"
        )
        y
    } else 0f

    val desc = if (isTurkish) mood.labelTr else mood.labelEn

    Box(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = desc }
            .testTag("melissa_mascot_${mood.name.lowercase()}")
            .graphicsLayer {
                scaleX = connectedScale
                scaleY = connectedScale
                translationY = pulseOffset
            }
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.24f),
                        Color(0xFF0A162B)
                    )
                )
            )
            .border(1.5.dp, accent.copy(alpha = 0.65f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
            val w = this.size.width
            val h = this.size.height
            val cx = w / 2f
            val cy = h * 0.56f

            val strokeColor = Color(0xFFEAF6FF)
            val furColor = Color(0xFFD6E4F0)
            val hornColor = Color(0xFF8FAAC4)

            // Horns (curved gently outward)
            val leftHorn = Path().apply {
                moveTo(cx - w * 0.16f, cy - h * 0.20f)
                quadraticTo(cx - w * 0.30f, cy - h * 0.44f, cx - w * 0.10f, cy - h * 0.44f)
            }
            val rightHorn = Path().apply {
                moveTo(cx + w * 0.16f, cy - h * 0.20f)
                quadraticTo(cx + w * 0.30f, cy - h * 0.44f, cx + w * 0.10f, cy - h * 0.44f)
            }
            drawPath(leftHorn, color = hornColor, style = Stroke(width = w * 0.065f, cap = StrokeCap.Round))
            drawPath(rightHorn, color = hornColor, style = Stroke(width = w * 0.065f, cap = StrokeCap.Round))

            // Ears
            drawOval(
                color = furColor.copy(alpha = 0.85f),
                topLeft = Offset(cx - w * 0.42f, cy - h * 0.16f),
                size = Size(w * 0.18f, h * 0.11f)
            )
            drawOval(
                color = furColor.copy(alpha = 0.85f),
                topLeft = Offset(cx + w * 0.24f, cy - h * 0.16f),
                size = Size(w * 0.18f, h * 0.11f)
            )

            // Friendly goat head
            drawOval(
                color = furColor,
                topLeft = Offset(cx - w * 0.27f, cy - h * 0.25f),
                size = Size(w * 0.54f, h * 0.48f)
            )

            // Little chin tuft
            val tuft = Path().apply {
                moveTo(cx - w * 0.08f, cy + h * 0.21f)
                lineTo(cx, cy + h * 0.32f)
                lineTo(cx + w * 0.08f, cy + h * 0.21f)
                close()
            }
            drawPath(tuft, color = Color(0xFFB8CCE0))

            // Eyes / Expression by mood
            when (mood) {
                MelissaMascotMood.CONNECTED -> {
                    // Cool sunglasses!
                    val lensW = w * 0.20f
                    val lensH = h * 0.12f
                    val lensY = cy - h * 0.09f
                    drawRoundRect(
                        color = Color(0xFF061322),
                        topLeft = Offset(cx - w * 0.22f, lensY),
                        size = Size(lensW, lensH),
                        cornerRadius = CornerRadius(6f, 6f)
                    )
                    drawRoundRect(
                        color = Color(0xFF061322),
                        topLeft = Offset(cx + w * 0.02f, lensY),
                        size = Size(lensW, lensH),
                        cornerRadius = CornerRadius(6f, 6f)
                    )
                    // Sunglasses cyan glint
                    drawLine(
                        color = CyanElectric.copy(alpha = 0.8f),
                        start = Offset(cx - w * 0.19f, lensY + lensH * 0.3f),
                        end = Offset(cx - w * 0.12f, lensY + lensH * 0.7f),
                        strokeWidth = 2.5f,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = CyanElectric.copy(alpha = 0.8f),
                        start = Offset(cx + w * 0.05f, lensY + lensH * 0.3f),
                        end = Offset(cx + w * 0.12f, lensY + lensH * 0.7f),
                        strokeWidth = 2.5f,
                        cap = StrokeCap.Round
                    )
                    // Bridge
                    drawLine(
                        color = EmeraldSafe,
                        start = Offset(cx - w * 0.02f, lensY + lensH * 0.38f),
                        end = Offset(cx + w * 0.02f, lensY + lensH * 0.38f),
                        strokeWidth = 3f
                    )
                    // Big happy smile
                    val smile = Path().apply {
                        moveTo(cx - w * 0.10f, cy + h * 0.10f)
                        quadraticTo(cx, cy + h * 0.19f, cx + w * 0.10f, cy + h * 0.10f)
                    }
                    drawPath(smile, color = Color(0xFF0B253A), style = Stroke(width = 3.2f, cap = StrokeCap.Round))
                }
                MelissaMascotMood.RECONNECTING -> {
                    // Closed hopeful eyes
                    val eyeStroke = Stroke(width = 3f, cap = StrokeCap.Round)
                    val lEye = Path().apply {
                        moveTo(cx - w * 0.17f, cy - h * 0.03f)
                        quadraticTo(cx - w * 0.11f, cy - h * 0.09f, cx - w * 0.05f, cy - h * 0.03f)
                    }
                    val rEye = Path().apply {
                        moveTo(cx + w * 0.05f, cy - h * 0.03f)
                        quadraticTo(cx + w * 0.11f, cy - h * 0.09f, cx + w * 0.17f, cy - h * 0.03f)
                    }
                    drawPath(lEye, color = Color(0xFF0B253A), style = eyeStroke)
                    drawPath(rEye, color = Color(0xFF0B253A), style = eyeStroke)
                    // Gentle serene smile
                    val calm = Path().apply {
                        moveTo(cx - w * 0.07f, cy + h * 0.10f)
                        quadraticTo(cx, cy + h * 0.14f, cx + w * 0.07f, cy + h * 0.10f)
                    }
                    drawPath(calm, color = Color(0xFF0B253A), style = Stroke(width = 2.6f, cap = StrokeCap.Round))
                    // Little folded prayer hooves below chin
                    val leftHoof = Path().apply {
                        moveTo(cx - w * 0.09f, cy + h * 0.36f)
                        lineTo(cx - w * 0.01f, cy + h * 0.21f)
                        lineTo(cx - w * 0.01f, cy + h * 0.37f)
                        close()
                    }
                    val rightHoof = Path().apply {
                        moveTo(cx + w * 0.09f, cy + h * 0.36f)
                        lineTo(cx + w * 0.01f, cy + h * 0.21f)
                        lineTo(cx + w * 0.01f, cy + h * 0.37f)
                        close()
                    }
                    drawPath(leftHoof, color = CyanElectric.copy(alpha = 0.9f))
                    drawPath(rightHoof, color = CyanElectric.copy(alpha = 0.9f))
                }
                MelissaMascotMood.ERROR -> {
                    // Concerned eyes + slight tilted brows
                    drawCircle(color = Color(0xFF0B253A), radius = w * 0.042f, center = Offset(cx - w * 0.11f, cy - h * 0.03f))
                    drawCircle(color = Color(0xFF0B253A), radius = w * 0.042f, center = Offset(cx + w * 0.11f, cy - h * 0.03f))
                    drawLine(
                        color = Color(0xFF0B253A),
                        start = Offset(cx - w * 0.17f, cy - h * 0.09f),
                        end = Offset(cx - w * 0.06f, cy - h * 0.13f),
                        strokeWidth = 2.5f,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = Color(0xFF0B253A),
                        start = Offset(cx + w * 0.17f, cy - h * 0.09f),
                        end = Offset(cx + w * 0.06f, cy - h * 0.13f),
                        strokeWidth = 2.5f,
                        cap = StrokeCap.Round
                    )
                    // Gentle worried mouth
                    val frown = Path().apply {
                        moveTo(cx - w * 0.08f, cy + h * 0.14f)
                        quadraticTo(cx, cy + h * 0.08f, cx + w * 0.08f, cy + h * 0.14f)
                    }
                    drawPath(frown, color = Color(0xFF0B253A), style = Stroke(width = 2.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                MelissaMascotMood.DISCONNECTED -> {
                    // Calm neutral eyes + small friendly mouth
                    drawCircle(color = Color(0xFF0B253A), radius = w * 0.040f, center = Offset(cx - w * 0.11f, cy - h * 0.03f))
                    drawCircle(color = Color(0xFF0B253A), radius = w * 0.040f, center = Offset(cx + w * 0.11f, cy - h * 0.03f))
                    drawCircle(color = strokeColor, radius = w * 0.014f, center = Offset(cx - w * 0.125f, cy - h * 0.042f))
                    drawCircle(color = strokeColor, radius = w * 0.014f, center = Offset(cx + w * 0.095f, cy - h * 0.042f))
                    drawLine(
                        color = Color(0xFF0B253A),
                        start = Offset(cx - w * 0.07f, cy + h * 0.11f),
                        end = Offset(cx + w * 0.07f, cy + h * 0.11f),
                        strokeWidth = 2.6f,
                        cap = StrokeCap.Round
                    )
                }
            }
        }
    }
}

/** Compact pill accompanying the mascot showing its current state caption. */
@Composable
fun MelissaMascotStatusPill(
    connectionState: ConnectionState,
    isTurkish: Boolean,
    animationsEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val mood = MelissaMascotMood.fromConnectionState(connectionState)
    val accent = when (mood) {
        MelissaMascotMood.CONNECTED -> EmeraldSafe
        MelissaMascotMood.RECONNECTING -> CyanElectric
        MelissaMascotMood.ERROR -> CrimsonAlert
        MelissaMascotMood.DISCONNECTED -> LocalGoatTokens.current.cardSecondaryContentColor
    }
    val caption = when (mood) {
        MelissaMascotMood.CONNECTED -> if (isTurkish) "Güvenli Tünel Aktif" else "Protected Tunnel Active"
        MelissaMascotMood.RECONNECTING -> if (isTurkish) "Bağlantı Deneniyor…" else "Establishing Connection…"
        MelissaMascotMood.ERROR -> if (isTurkish) "Bağlantı Dikkat Gerektiriyor" else "Attention Required"
        MelissaMascotMood.DISCONNECTED -> if (isTurkish) "Bağlantıya Hazır" else "Ready to Connect"
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(accent.copy(alpha = 0.12f))
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        MelissaMascotBadge(
            connectionState = connectionState,
            animationsEnabled = animationsEnabled,
            isTurkish = isTurkish,
            size = 38.dp
        )
        Spacer(Modifier.width(8.dp))
        Column {
            Text(
                text = com.example.util.AppVersionInfo.PRODUCT_NAME,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = accent
            )
            Text(
                text = caption,
                style = MaterialTheme.typography.labelSmall,
                color = LocalGoatTokens.current.cardContentColor
            )
        }
        Spacer(Modifier.height(1.dp))
    }
}

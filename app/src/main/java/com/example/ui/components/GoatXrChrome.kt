package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.GoatThemeStyle
import com.example.ui.theme.LocalGoatTokens
import com.example.ui.theme.TurquoiseVivid
import com.example.ui.theme.VioletAura

/**
 * Full-screen atmospheric gradient canvas adapting to the active GoatThemeStyle.
 */
@Composable
fun GoatXrBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val tokens = LocalGoatTokens.current
    val accent = tokens.config.accent
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(tokens.backdropTop, tokens.backdropBottom)
                )
            )
    ) {
        if (tokens.config.themeStyle != GoatThemeStyle.METRO_UI) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val glowAlpha = if (tokens.effectiveDark) 0.14f else 0.10f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(accent.primary.copy(alpha = glowAlpha), Color.Transparent),
                        center = Offset(size.width * 0.18f, size.height * 0.12f),
                        radius = size.width * 0.65f
                    ),
                    radius = size.width * 0.65f,
                    center = Offset(size.width * 0.18f, size.height * 0.12f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(accent.tertiary.copy(alpha = glowAlpha * 0.9f), Color.Transparent),
                        center = Offset(size.width * 0.88f, size.height * 0.38f),
                        radius = size.width * 0.55f
                    ),
                    radius = size.width * 0.55f,
                    center = Offset(size.width * 0.88f, size.height * 0.38f)
                )
            }
        }
        content()
    }
}

/**
 * Theme-aware Bootstrap 5.3 / Glassmorphism card surface with dynamic WCAG AA content contrast.
 */
@Composable
fun GoatGlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    highlightBorder: Color? = null,
    contentPadding: Dp? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val tokens = LocalGoatTokens.current
    val shape = RoundedCornerShape(tokens.cardCorner)
    val padding = contentPadding ?: tokens.unitPadding
    val borderColor = highlightBorder ?: tokens.cardBorder

    Surface(
        modifier = modifier
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = tokens.cardTint,
        contentColor = tokens.cardContentColor,
        border = BorderStroke(tokens.borderWidth, borderColor),
        tonalElevation = if (tokens.config.themeStyle == GoatThemeStyle.MATERIAL_UI) 4.dp else 0.dp
    ) {
        CompositionLocalProvider(LocalContentColor provides tokens.cardContentColor) {
            Box {
                if (tokens.isGlossyAero) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.5.dp)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        Color.Transparent,
                                        Color.White.copy(alpha = 0.45f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(padding),
                    content = content
                )
            }
        }
    }
}

/**
 * Minimal geometric GoatXr goat-horn emblem drawn cleanly on Canvas.
 */
@Composable
fun GoatXrLogo(
    modifier: Modifier = Modifier,
    size: Dp = 32.dp
) {
    val tokens = LocalGoatTokens.current
    val gradient = Brush.linearGradient(
        listOf(
            tokens.config.accent.primary,
            TurquoiseVivid,
            VioletAura
        )
    )
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = w * 0.10f, cap = StrokeCap.Round, join = StrokeJoin.Round)

        // Left & right sweeping goat horns
        val hornsPath = Path().apply {
            moveTo(w * 0.50f, h * 0.36f)
            cubicTo(w * 0.38f, h * 0.14f, w * 0.14f, h * 0.12f, w * 0.10f, h * 0.32f)
            cubicTo(w * 0.08f, h * 0.44f, w * 0.16f, h * 0.54f, w * 0.27f, h * 0.57f)

            moveTo(w * 0.50f, h * 0.36f)
            cubicTo(w * 0.62f, h * 0.14f, w * 0.86f, h * 0.12f, w * 0.90f, h * 0.32f)
            cubicTo(w * 0.92f, h * 0.44f, w * 0.84f, h * 0.54f, w * 0.73f, h * 0.57f)
        }
        drawPath(path = hornsPath, brush = gradient, style = stroke)

        // Minimal geometric shield-X jaw
        val shieldPath = Path().apply {
            moveTo(w * 0.30f, h * 0.48f)
            lineTo(w * 0.50f, h * 0.88f)
            lineTo(w * 0.70f, h * 0.48f)
            moveTo(w * 0.38f, h * 0.64f)
            lineTo(w * 0.62f, h * 0.64f)
        }
        drawPath(path = shieldPath, brush = gradient, style = stroke)
    }
}

/**
 * Circular Country Flag Badge. Displays verified ISO flag or clean '?' badge when unverified.
 */
@Composable
fun CircularFlagBadge(
    countryCode: String?,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp
) {
    val flagEmoji = countryCodeToFlag(countryCode)
    val bg = if (flagEmoji != null) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = flagEmoji ?: "?",
            style = if (flagEmoji != null) {
                MaterialTheme.typography.titleMedium
            } else {
                MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
            },
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

fun countryCodeToFlag(code: String?): String? {
    val clean = code?.trim()?.uppercase() ?: return null
    if (clean.length != 2 || clean == "UN" || clean == "XX" || !clean.all { it in 'A'..'Z' }) {
        return null
    }
    val first = Character.codePointAt(clean, 0) - 0x41 + 0x1F1E6
    val second = Character.codePointAt(clean, 1) - 0x41 + 0x1F1E6
    return String(Character.toChars(first)) + String(Character.toChars(second))
}

@Composable
fun StatusBadge(
    text: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGoatTokens.current
    val shape = RoundedCornerShape(tokens.pillCorner)
    Box(
        modifier = modifier
            .clip(shape)
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.45f), shape)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

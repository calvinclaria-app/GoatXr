package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.pow

// Core GoatXr Navy & High-Contrast Palette (WCAG AA compliant)
val NavyAbyss = Color(0xFF060B18)
val NavyCanvas = Color(0xFF081124)
val NavySurface = Color(0xFF0F1B35)
val NavySurfaceElevated = Color(0xFF162544)
val NavyBorder = Color(0x4D7DD3FC)

val CyanElectric = Color(0xFF22D3EE)
val TurquoiseVivid = Color(0xFF14B8A6)
val VioletAura = Color(0xFF8B5CF6)
val CobaltBright = Color(0xFF38BDF8)
val EmeraldSafe = Color(0xFF10B981)
val AmberWarn = Color(0xFFF59E0B)
val CrimsonAlert = Color(0xFFEF4444)

// High-Contrast Dark Text Tokens
val DarkPrimaryText = Color(0xFFF8FAFC)      // ~17.5:1 on NavyCanvas
val DarkSecondaryText = Color(0xFFCBD5E1)    // ~11.8:1 on NavySurface (readable gray)
val DarkMutedText = Color(0xFF94A3B8)        // ~5.6:1 on NavySurface (never over-darkened)
val DarkInputOutline = Color(0xFF475569)

// Light palette tokens
val FrostedSnow = Color(0xFFF3F7FC)
val FrostedCardLight = Color(0xFFFFFFFF)
val FrostedSurfaceVariant = Color(0xFFE2EBF6)
val InkDeep = Color(0xFF0B1324)
val InkMuted = Color(0xFF334155)             // >= 9:1 on white

// Frutiger Aero specific
val AeroSkyDark = Color(0xFF062038)
val AeroAquaDark = Color(0xFF0B3554)
val AeroSkyLight = Color(0xFFE0F7FA)
val AeroMint = Color(0xFF00E5FF)
val AeroLeaf = Color(0xFF22C55E)

// Metro UI specific
val MetroBlack = Color(0xFF0A0E17)
val MetroTileDark = Color(0xFF121A2B)
val MetroLightBg = Color(0xFFF0F4F8)
val MetroTileLight = Color(0xFFFFFFFF)

enum class GoatCardColor(
    val id: String,
    val label: String,
    val darkFill: Color,
    val lightFill: Color,
    val borderColor: Color
) {
    DEFAULT("default", "Default Navy / Frost", NavySurface, FrostedCardLight, CyanElectric),
    CYAN("cyan", "Cyan", Color(0xFF083344), Color(0xFFCFFAFE), CyanElectric),
    TURQUOISE("turquoise", "Turquoise", Color(0xFF042F2E), Color(0xFFCCFBF1), TurquoiseVivid),
    PURPLE("purple", "Purple", Color(0xFF2E1065), Color(0xFFEDE9FE), VioletAura),
    BLUE("blue", "Blue", Color(0xFF0C2447), Color(0xFFDBEAFE), CobaltBright),
    GREEN("green", "Green", Color(0xFF052E16), Color(0xFFD1FAE5), EmeraldSafe),
    ORANGE("orange", "Orange", Color(0xFF431407), Color(0xFFFFEDD5), AmberWarn),
    PINK("pink", "Pink", Color(0xFF500724), Color(0xFFFCE7F3), Color(0xFFF472B6)),
    NEUTRAL_GRAY("gray", "Neutral Gray", Color(0xFF1E293B), Color(0xFFE2E8F0), Color(0xFF94A3B8))
}

object ContrastUtils {
    fun relativeLuminance(color: Color): Double {
        fun channel(c: Float): Double {
            val v = c.toDouble()
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
    }

    fun contrastRatio(a: Color, b: Color): Double {
        val l1 = relativeLuminance(a)
        val l2 = relativeLuminance(b)
        val lighter = maxOf(l1, l2)
        val darker = minOf(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    fun bestTextOn(background: Color): Color {
        val lightRatio = contrastRatio(DarkPrimaryText, background)
        val darkRatio = contrastRatio(InkDeep, background)
        return if (lightRatio >= darkRatio) DarkPrimaryText else InkDeep
    }

    fun bestSecondaryTextOn(background: Color): Color {
        val lightRatio = contrastRatio(DarkSecondaryText, background)
        val darkRatio = contrastRatio(InkMuted, background)
        return if (lightRatio >= darkRatio) DarkSecondaryText else InkMuted
    }
}

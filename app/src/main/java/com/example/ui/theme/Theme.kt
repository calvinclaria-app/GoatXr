package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class ThemeMode(val id: String) {
    SYSTEM("system"),
    DARK("dark"),
    LIGHT("light"),
    COLORED_CARDS("colored_cards")
}

enum class GoatThemeStyle(val displayName: String, val subtitle: String) {
    IOS("iOS", "Frosted navy glass & smooth squircle depth"),
    MATERIAL_UI("Material UI", "Expressive Material 3 tonal surfaces"),
    GLASS_AERO("GlassAero", "Translucent smoked ice & specular edges"),
    METRO_UI("Metro UI", "Sharp geometric tiles & high contrast"),
    FRUTIGER_AERO("Frutiger Aero", "Glossy aqua highlights & aurora sheen")
}

enum class GoatAccent(val label: String, val primary: Color, val secondary: Color, val tertiary: Color) {
    CYAN("Cyan Electric", CyanElectric, TurquoiseVivid, VioletAura),
    TURQUOISE("Turquoise Pulse", TurquoiseVivid, CyanElectric, CobaltBright),
    VIOLET("Violet Quantum", VioletAura, CyanElectric, TurquoiseVivid),
    EMERALD("Emerald Shield", EmeraldSafe, TurquoiseVivid, CobaltBright),
    AMBER("Amber Horizon", AmberWarn, CyanElectric, VioletAura)
}

enum class InterfaceDensity(val label: String, val paddingScale: Float) {
    COMFORTABLE("Comfortable", 1.0f),
    COMPACT("Compact", 0.85f)
}

@Immutable
data class ThemeConfiguration(
    val themeStyle: GoatThemeStyle = GoatThemeStyle.IOS,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val darkMode: Boolean = true,
    val accent: GoatAccent = GoatAccent.CYAN,
    val cardColor: GoatCardColor = GoatCardColor.DEFAULT,
    val animationsEnabled: Boolean = true,
    val blurIntensity: Float = 0.72f,
    val density: InterfaceDensity = InterfaceDensity.COMFORTABLE
)

@Immutable
data class GoatVisualTokens(
    val config: ThemeConfiguration,
    val effectiveDark: Boolean,
    val cardCorner: Dp,
    val pillCorner: Dp,
    val borderWidth: Dp,
    val glassAlpha: Float,
    val cardTint: Color,
    val cardContentColor: Color,
    val cardSecondaryContentColor: Color,
    val cardBorder: Color,
    val backdropTop: Color,
    val backdropBottom: Color,
    val accentGradient: Brush,
    val isSharpTiles: Boolean,
    val isGlossyAero: Boolean,
    val unitPadding: Dp
)

val LocalGoatTokens = staticCompositionLocalOf {
    GoatVisualTokens(
        config = ThemeConfiguration(),
        effectiveDark = true,
        cardCorner = 20.dp,
        pillCorner = 28.dp,
        borderWidth = 1.dp,
        glassAlpha = 0.86f,
        cardTint = NavySurface.copy(alpha = 0.90f),
        cardContentColor = DarkPrimaryText,
        cardSecondaryContentColor = DarkSecondaryText,
        cardBorder = CyanElectric.copy(alpha = 0.28f),
        backdropTop = NavyAbyss,
        backdropBottom = NavyCanvas,
        accentGradient = Brush.linearGradient(listOf(CyanElectric, TurquoiseVivid, VioletAura)),
        isSharpTiles = false,
        isGlossyAero = false,
        unitPadding = 16.dp
    )
}

@Composable
fun GoatXrTheme(
    config: ThemeConfiguration = ThemeConfiguration(),
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val dark = when (config.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.COLORED_CARDS -> config.darkMode
    }
    val accent = config.accent

    val colorScheme: ColorScheme = when (config.themeStyle) {
        GoatThemeStyle.MATERIAL_UI -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                buildGoatScheme(dark, accent, NavyCanvas, NavySurface, FrostedSnow)
            }
        }
        GoatThemeStyle.IOS -> buildGoatScheme(dark, accent, NavyAbyss, NavySurface, FrostedSnow)
        GoatThemeStyle.GLASS_AERO -> buildGoatScheme(dark, accent, Color(0xFF040A16), Color(0xFF0D182F), Color(0xFFEAF2FA))
        GoatThemeStyle.METRO_UI -> buildGoatScheme(dark, accent, MetroBlack, MetroTileDark, MetroLightBg)
        GoatThemeStyle.FRUTIGER_AERO -> buildGoatScheme(dark, accent, AeroSkyDark, AeroAquaDark, AeroSkyLight)
    }

    val cardCorner = when (config.themeStyle) {
        GoatThemeStyle.IOS -> 20.dp
        GoatThemeStyle.MATERIAL_UI -> 18.dp
        GoatThemeStyle.GLASS_AERO -> 22.dp
        GoatThemeStyle.METRO_UI -> 6.dp
        GoatThemeStyle.FRUTIGER_AERO -> 18.dp
    }
    val pillCorner = if (config.themeStyle == GoatThemeStyle.METRO_UI) 6.dp else 50.dp
    val borderWidth = when (config.themeStyle) {
        GoatThemeStyle.METRO_UI -> 1.5.dp
        GoatThemeStyle.GLASS_AERO, GoatThemeStyle.FRUTIGER_AERO -> 1.2.dp
        else -> 1.dp
    }
    val glassAlpha = when (config.themeStyle) {
        GoatThemeStyle.GLASS_AERO -> (0.72f + (1f - config.blurIntensity) * 0.2f).coerceIn(0.70f, 0.94f)
        GoatThemeStyle.IOS -> (0.84f + (1f - config.blurIntensity) * 0.12f).coerceIn(0.80f, 0.96f)
        GoatThemeStyle.FRUTIGER_AERO -> 0.88f
        GoatThemeStyle.METRO_UI -> 0.97f
        GoatThemeStyle.MATERIAL_UI -> 0.96f
    }

    val selectedCardBase = if (config.cardColor != GoatCardColor.DEFAULT || config.themeMode == ThemeMode.COLORED_CARDS) {
        val chosen = if (config.cardColor == GoatCardColor.DEFAULT) GoatCardColor.CYAN else config.cardColor
        if (dark) chosen.darkFill else chosen.lightFill
    } else {
        if (!dark) colorScheme.surface else colorScheme.surfaceVariant
    }
    val cardTint = selectedCardBase.copy(alpha = if (!dark && config.cardColor == GoatCardColor.DEFAULT) 0.96f else glassAlpha)
    val cardPrimaryContent = ContrastUtils.bestTextOn(selectedCardBase)
    val cardSecondaryContent = ContrastUtils.bestSecondaryTextOn(selectedCardBase)

    val cardBorder = when {
        config.cardColor != GoatCardColor.DEFAULT -> config.cardColor.borderColor.copy(alpha = 0.55f)
        config.themeStyle == GoatThemeStyle.METRO_UI -> accent.primary.copy(alpha = 0.55f)
        config.themeStyle == GoatThemeStyle.GLASS_AERO -> Color.White.copy(alpha = if (dark) 0.22f else 0.65f)
        config.themeStyle == GoatThemeStyle.FRUTIGER_AERO -> Color(0xFF7DD3FC).copy(alpha = if (dark) 0.40f else 0.85f)
        config.themeStyle == GoatThemeStyle.IOS -> accent.primary.copy(alpha = if (dark) 0.24f else 0.22f)
        else -> colorScheme.outlineVariant.copy(alpha = 0.65f)
    }

    val backdropTop = colorScheme.background
    val backdropBottom = when {
        !dark && config.themeStyle == GoatThemeStyle.FRUTIGER_AERO -> Color(0xFFCFFAFE)
        !dark -> Color(0xFFE2EBF7)
        config.themeStyle == GoatThemeStyle.FRUTIGER_AERO -> Color(0xFF0A2E46)
        config.themeStyle == GoatThemeStyle.IOS -> Color(0xFF0C1830)
        config.themeStyle == GoatThemeStyle.GLASS_AERO -> Color(0xFF0A142B)
        else -> colorScheme.surface
    }

    val tokens = GoatVisualTokens(
        config = config.copy(darkMode = dark),
        effectiveDark = dark,
        cardCorner = cardCorner,
        pillCorner = pillCorner,
        borderWidth = borderWidth,
        glassAlpha = glassAlpha,
        cardTint = cardTint,
        cardContentColor = cardPrimaryContent,
        cardSecondaryContentColor = cardSecondaryContent,
        cardBorder = cardBorder,
        backdropTop = backdropTop,
        backdropBottom = backdropBottom,
        accentGradient = Brush.linearGradient(listOf(accent.primary, accent.secondary, accent.tertiary)),
        isSharpTiles = config.themeStyle == GoatThemeStyle.METRO_UI,
        isGlossyAero = config.themeStyle == GoatThemeStyle.FRUTIGER_AERO || config.themeStyle == GoatThemeStyle.GLASS_AERO,
        unitPadding = (16f * config.density.paddingScale).dp
    )

    val shapes = Shapes(
        small = RoundedCornerShape((cardCorner.value * 0.55f).dp),
        medium = RoundedCornerShape(cardCorner),
        large = RoundedCornerShape((cardCorner.value * 1.25f).dp)
    )

    CompositionLocalProvider(LocalGoatTokens provides tokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = GoatTypography,
            shapes = shapes,
            content = content
        )
    }
}

private fun buildGoatScheme(
    dark: Boolean,
    accent: GoatAccent,
    darkBg: Color,
    darkSurface: Color,
    lightBg: Color
): ColorScheme {
    return if (dark) {
        darkColorScheme(
            primary = accent.primary,
            onPrimary = Color(0xFF04101E),
            primaryContainer = accent.primary.copy(alpha = 0.24f),
            onPrimaryContainer = DarkPrimaryText,
            secondary = accent.secondary,
            onSecondary = Color(0xFF041714),
            secondaryContainer = accent.secondary.copy(alpha = 0.22f),
            onSecondaryContainer = DarkPrimaryText,
            tertiary = accent.tertiary,
            onTertiary = DarkPrimaryText,
            tertiaryContainer = accent.tertiary.copy(alpha = 0.24f),
            onTertiaryContainer = DarkPrimaryText,
            background = darkBg,
            onBackground = DarkPrimaryText,
            surface = darkSurface,
            onSurface = DarkPrimaryText,
            surfaceVariant = NavySurfaceElevated,
            onSurfaceVariant = DarkSecondaryText,
            outline = DarkInputOutline,
            outlineVariant = Color(0xFF28354E),
            error = CrimsonAlert,
            onError = Color.White
        )
    } else {
        lightColorScheme(
            primary = Color(
                red = (accent.primary.red * 0.65f).coerceIn(0f, 1f),
                green = (accent.primary.green * 0.65f).coerceIn(0f, 1f),
                blue = (accent.primary.blue * 0.75f).coerceIn(0f, 1f)
            ),
            onPrimary = Color.White,
            primaryContainer = accent.primary.copy(alpha = 0.16f),
            onPrimaryContainer = InkDeep,
            secondary = accent.secondary,
            onSecondary = Color.White,
            secondaryContainer = accent.secondary.copy(alpha = 0.16f),
            onSecondaryContainer = InkDeep,
            tertiary = accent.tertiary,
            onTertiary = Color.White,
            background = lightBg,
            onBackground = InkDeep,
            surface = FrostedCardLight,
            onSurface = InkDeep,
            surfaceVariant = FrostedSurfaceVariant,
            onSurfaceVariant = InkMuted,
            outline = Color(0xFF94A3B8),
            outlineVariant = Color(0xFFCBD5E1),
            error = CrimsonAlert,
            onError = Color.White
        )
    }
}

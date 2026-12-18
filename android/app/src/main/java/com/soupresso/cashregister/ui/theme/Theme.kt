package com.soupresso.cashregister.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color

data class AppColors(
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val bgCard: Color,
    val borderLight: Color,
    val borderMed: Color,
)

internal val LightAppColors = AppColors(
    textPrimary   = Color(0xFF1A1A1A),
    textSecondary = Color(0xFF555555),
    textTertiary  = Color(0xFF999999),
    bgCard        = Color(0xFFFFFFFF),
    borderLight   = Color(0x0F000000),
    borderMed     = Color(0x1A000000),
)

internal val DarkAppColors = AppColors(
    textPrimary   = Color(0xFFEDE8DC),
    textSecondary = Color(0xFFB8B4A8),
    textTertiary  = Color(0xFF8A8678),
    bgCard        = Color(0xFF252820),
    borderLight   = Color(0x22EDE8DC),
    borderMed     = Color(0x44EDE8DC),
)

val LocalAppColors = staticCompositionLocalOf { LightAppColors }

internal val LightColors = lightColorScheme(
    primary = BrandGreen,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB7F0D4),
    onPrimaryContainer = Color(0xFF002114),
    secondary = BrandGold,
    onSecondary = Color.White,
    surface = BgWhite,
    onSurface = Color(0xFF1A1A1A),
    surfaceVariant = Color(0xFFF4F6F4),
    onSurfaceVariant = Color(0xFF555555),
    background = BgWarm,
    onBackground = TextPrimary,
    error = RedNegative,
    onError = Color.White,
    outline = BorderMed,
)

internal val DarkColors = darkColorScheme(
    primary = BrandGreenLight,
    onPrimary = Color(0xFF002114),
    primaryContainer = Color(0xFF004D27),
    onPrimaryContainer = Color(0xFFB7F0D4),
    secondary = BrandGold,
    onSecondary = Color(0xFF3A2800),
    surface = DarkBgWhite,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkBgCard,
    onSurfaceVariant = DarkTextSecondary,
    background = DarkBgWarm,
    onBackground = DarkTextPrimary,
    error = RedNegative,
    onError = Color.White,
    outline = DarkBorderMed,
)

enum class ThemeMode { LIGHT, DARK, SYSTEM }

val LocalThemeMode = compositionLocalOf { ThemeMode.SYSTEM }

@Composable
fun SoupressoTheme(themeMode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val isDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val spec = tween<Color>(durationMillis = 300, easing = FastOutSlowInEasing)
    val target = if (isDark) DarkColors else LightColors
    val targetApp = if (isDark) DarkAppColors else LightAppColors

    val animScheme = target.copy(
        background       = animateColorAsState(target.background, spec, label = "bg").value,
        surface          = animateColorAsState(target.surface, spec, label = "surf").value,
        surfaceVariant   = animateColorAsState(target.surfaceVariant, spec, label = "surfV").value,
        onBackground     = animateColorAsState(target.onBackground, spec, label = "onBg").value,
        onSurface        = animateColorAsState(target.onSurface, spec, label = "onSurf").value,
        onSurfaceVariant = animateColorAsState(target.onSurfaceVariant, spec, label = "onSurfV").value,
        outline          = animateColorAsState(target.outline, spec, label = "outline").value,
    )

    CompositionLocalProvider(
        LocalThemeMode provides themeMode,
        LocalAppColors provides targetApp,
    ) {
        MaterialTheme(
            colorScheme = animScheme,
            typography = SoupressoTypography,
            content = content,
        )
    }
}

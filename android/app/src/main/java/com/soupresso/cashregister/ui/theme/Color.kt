package com.soupresso.cashregister.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BrandGreen = Color(0xFF1F5C42)
val BrandGreenLight = Color(0xFF1F8C5A)
val BrandGold = Color(0xFFC98A1F)
val BrandPaprika = Color(0xFFC1502E)

val BgWarm = Color(0xFFF4F6F4)
val BgWhite = Color(0xFFFFFFFF)
val BgCard = Color(0xFFFFFFFF)
val BorderLight = Color(0x1A2B2118)
val BorderMed = Color(0x2E2B2118)

val TextPrimary = Color(0xFF2B2118)
val TextSecondary = Color(0xFF6E5F4E)
val TextTertiary = Color(0xFF9C9080)

val GreenPositive = Color(0xFF1F8C5A)
val RedNegative = Color(0xFFD14343)
val AmberWarn = Color(0xFFC1791A)

val DarkSurface = Color(0xFF1C1C1E)
val DarkBackground = Color(0xFF121212)

// Dark mode warm palette
// Theme-aware accessor — use in @Composable functions
val appColors: AppColors
    @Composable get() = LocalAppColors.current

val DarkBgWarm = Color(0xFF131510)
val DarkBgWhite = Color(0xFF1E211A)
val DarkBgCard = Color(0xFF252820)
val DarkTextPrimary = Color(0xFFEDE8DC)
val DarkTextSecondary = Color(0xFFB8B4A8)
val DarkTextTertiary = Color(0xFF8A8678)
val DarkBorderLight = Color(0x22EDE8DC)
val DarkBorderMed = Color(0x44EDE8DC)

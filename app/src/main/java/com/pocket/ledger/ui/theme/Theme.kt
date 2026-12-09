package com.pocket.ledger.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// 二次元主题色板：深夜紫底 + 霓虹青/樱粉
val Ink = Color(0xFF0B0916)
val Mist = Color(0xFF171226)
val Cyan = Color(0xFF7BD5FF)
val Sakura = Color(0xFFFF7BD5)
val Violet = Color(0xFFC9A4FF)
val Mint = Color(0xFF7BFFC8)
val Amber = Color(0xFFFFC97B)
val TextMain = Color(0xFFF2EEFF)
val TextDim = Color(0xFFB9B2D6)
val Draft = Color(0x33FFFFFF)
val GlassFill = Color(0x8C171226)
val GlassFillLight = Color(0x661D1733)
val Danger = Color(0xFFFF6B81)

private val DarkColors = darkColorScheme(
    primary = Cyan,
    onPrimary = Color(0xFF04121A),
    primaryContainer = Color(0xFF10394D),
    onPrimaryContainer = Color(0xFFD7F3FF),
    secondary = Sakura,
    onSecondary = Color(0xFF2A0518),
    secondaryContainer = Color(0xFF4A1030),
    onSecondaryContainer = Color(0xFFFFD9EC),
    tertiary = Violet,
    onTertiary = Color(0xFF1B0B33),
    background = Ink,
    onBackground = TextMain,
    surface = Mist,
    onSurface = TextMain,
    surfaceVariant = Color(0xFF2A2340),
    onSurfaceVariant = TextDim,
    error = Danger,
    onError = Color(0xFF2B0008),
    outline = Color(0x4DFFFFFF),
)

// 分类图表配色（循环使用）
val ChartPalette = listOf(
    Cyan, Sakura, Violet, Mint, Amber, Color(0xFF8FB8FF), Color(0xFFFF9E7B),
    Color(0xFF9DFF7B), Color(0xFFE47BFF), Color(0xFFFF7B7B),
)

private val AppTypography = Typography(
    displaySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 34.sp, letterSpacing = 0.sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 24.sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 20.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 18.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 16.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 15.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 13.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 13.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 11.sp),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun LedgerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}

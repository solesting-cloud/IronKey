package com.ironkey.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object IronColors {
    val Obsidian = Color(0xFF060911)
    val Carbon = Color(0xFF0E1420)
    val Slate = Color(0xFF151E2E)
    val TitaniumBorder = Color(0xFF24324A)
    val Ivory = Color(0xFFF8FAFC)
    val Steel = Color(0xFF94A3B8)
    val CyanAccent = Color(0xFF38BDF8)
    val CyanDim = Color(0xFF0C2E47)
    val Emerald = Color(0xFF10B981)
    val Amber = Color(0xFFF59E0B)
    val Crimson = Color(0xFFEF4444)
    val VioletAccent = Color(0xFFA78BFA)
}

private val IronDarkColorScheme = darkColorScheme(
    primary = IronColors.CyanAccent,
    onPrimary = IronColors.Obsidian,
    primaryContainer = IronColors.CyanDim,
    onPrimaryContainer = IronColors.CyanAccent,
    secondary = IronColors.Emerald,
    onSecondary = IronColors.Obsidian,
    background = IronColors.Obsidian,
    onBackground = IronColors.Ivory,
    surface = IronColors.Carbon,
    onSurface = IronColors.Ivory,
    surfaceVariant = IronColors.Slate,
    onSurfaceVariant = IronColors.Steel,
    outline = IronColors.TitaniumBorder,
    error = IronColors.Crimson,
    onError = IronColors.Ivory
)

private val IronTypography = Typography(
    headlineLarge = TextStyle(
        fontSize = 30.sp,
        lineHeight = 36.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.5).sp,
        color = IronColors.Ivory
    ),
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp,
        color = IronColors.Ivory
    ),
    titleLarge = TextStyle(
        fontSize = 19.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.2.sp,
        color = IronColors.Ivory
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
        color = IronColors.Ivory
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.SemiBold,
        color = IronColors.Ivory
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal,
        color = IronColors.Ivory
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
        color = IronColors.Ivory
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Normal,
        color = IronColors.Steel
    ),
    labelLarge = TextStyle(
        fontSize = 13.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.2.sp,
        color = IronColors.Ivory
    ),
    labelMedium = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.4.sp,
        color = IronColors.Steel,
        fontFamily = FontFamily.SansSerif
    )
)

@Composable
fun IronKeyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = IronDarkColorScheme,
        typography = IronTypography,
        content = content
    )
}

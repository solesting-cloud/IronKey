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
    val Obsidian = Color(0xFF050608)        // Deep OLED background
    val Carbon = Color(0xFF0D1117)          // Primary card surface
    val Slate = Color(0xFF161B22)           // Elevated surface / inputs
    val TitaniumBorder = Color(0xFF28303D)  // Crisp hairline borders
    val Ivory = Color(0xFFF4F6FA)           // Pure high-contrast primary text
    val Steel = Color(0xFF8B949E)           // Secondary muted text
    val CyanAccent = Color(0xFF38BDF8)      // Crisp electric ice-blue accent
    val CyanDim = Color(0xFF0C2D42)         // Accent tint surface
    val Emerald = Color(0xFF10B981)         // Secure / Strong
    val Amber = Color(0xFFF59E0B)           // Warning / Fair
    val Crimson = Color(0xFFEF4444)         // Danger / Weak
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
    outlineVariant = Color(0xFF1C212B),
    error = IronColors.Crimson,
    onError = IronColors.Ivory
)

val IronTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        letterSpacing = (-0.5).sp,
        color = IronColors.Ivory
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        letterSpacing = (-0.2).sp,
        color = IronColors.Ivory
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        color = IronColors.Ivory
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        color = IronColors.Ivory
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        color = IronColors.Ivory
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        color = IronColors.Steel
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        letterSpacing = 0.5.sp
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

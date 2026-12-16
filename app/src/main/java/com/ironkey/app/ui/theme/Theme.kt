package com.ironkey.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object IronColors {
    var isDark by mutableStateOf(true)

    val Obsidian: Color
        get() = if (isDark) Color(0xFF070B14) else Color(0xFFEAF0F8)

    val Carbon: Color
        get() = if (isDark) Color(0xFF101827) else Color(0xFFFFFFFF)

    val Slate: Color
        get() = if (isDark) Color(0xFF182438) else Color(0xFFF3F7FC)

    val TitaniumBorder: Color
        get() = if (isDark) Color(0xFF283A56) else Color(0xFFCBD5E1)

    val BevelHighlight: Color
        get() = if (isDark) Color(0xFF3E567C) else Color(0xFFFFFFFF)

    val BevelShadow: Color
        get() = if (isDark) Color(0xFF030509) else Color(0xFFB8C6D9)

    val Ivory: Color
        get() = if (isDark) Color(0xFFF8FAFC) else Color(0xFF0F172A)

    val Steel: Color
        get() = if (isDark) Color(0xFF94A3B8) else Color(0xFF475569)

    val CyanAccent: Color
        get() = if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)

    val CyanDim: Color
        get() = if (isDark) Color(0xFF0C2E47) else Color(0xFFE0F2FE)

    val Cyan3DShadow: Color
        get() = if (isDark) Color(0xFF0369A1) else Color(0xFF0369A1)

    val Emerald: Color
        get() = if (isDark) Color(0xFF10B981) else Color(0xFF059669)

    val Amber: Color
        get() = if (isDark) Color(0xFFF59E0B) else Color(0xFFD97706)

    val Crimson: Color
        get() = if (isDark) Color(0xFFEF4444) else Color(0xFFDC2626)

    val VioletAccent: Color
        get() = if (isDark) Color(0xFFA78BFA) else Color(0xFF7C3AED)
}

private fun buildColorScheme(dark: Boolean) = if (dark) {
    darkColorScheme(
        primary = IronColors.CyanAccent,
        onPrimary = Color(0xFF060911),
        primaryContainer = IronColors.CyanDim,
        onPrimaryContainer = IronColors.CyanAccent,
        secondary = IronColors.Emerald,
        onSecondary = Color(0xFF060911),
        background = IronColors.Obsidian,
        onBackground = IronColors.Ivory,
        surface = IronColors.Carbon,
        onSurface = IronColors.Ivory,
        surfaceVariant = IronColors.Slate,
        onSurfaceVariant = IronColors.Steel,
        outline = IronColors.TitaniumBorder,
        error = IronColors.Crimson,
        onError = Color.White
    )
} else {
    lightColorScheme(
        primary = IronColors.CyanAccent,
        onPrimary = Color.White,
        primaryContainer = IronColors.CyanDim,
        onPrimaryContainer = IronColors.CyanAccent,
        secondary = IronColors.Emerald,
        onSecondary = Color.White,
        background = IronColors.Obsidian,
        onBackground = IronColors.Ivory,
        surface = IronColors.Carbon,
        onSurface = IronColors.Ivory,
        surfaceVariant = IronColors.Slate,
        onSurfaceVariant = IronColors.Steel,
        outline = IronColors.TitaniumBorder,
        error = IronColors.Crimson,
        onError = Color.White
    )
}

private fun buildTypography() = Typography(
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
fun IronKeyTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    IronColors.isDark = darkTheme
    MaterialTheme(
        colorScheme = buildColorScheme(darkTheme),
        typography = buildTypography(),
        content = content
    )
}

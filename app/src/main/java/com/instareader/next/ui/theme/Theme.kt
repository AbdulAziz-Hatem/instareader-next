package com.instareader.next.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// WCAG 2.0 AA high-contrast palette (contrast ratio >= 4.5:1 for normal text)
private val LightColors = lightColorScheme(
    primary = Color(0xFF4A148C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFEDE7F6),
    onPrimaryContainer = Color(0xFF21005D),
    secondary = Color(0xFF005B4F),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE0F2F1),
    onSecondaryContainer = Color(0xFF00201C),
    background = Color(0xFFFAFAFC),
    onBackground = Color(0xFF141418),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF141418),
    surfaceVariant = Color(0xFFECEAEF),
    onSurfaceVariant = Color(0xFF3A3842),
    error = Color(0xFFB00020),
    onError = Color(0xFFFFFFFF)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFD0BCFF),
    onPrimary = Color(0xFF24005B),
    primaryContainer = Color(0xFF3E1F75),
    onPrimaryContainer = Color(0xFFF3EBFF),
    secondary = Color(0xFF80CBC4),
    onSecondary = Color(0xFF002D27),
    secondaryContainer = Color(0xFF004D40),
    onSecondaryContainer = Color(0xFFE0F2F1),
    background = Color(0xFF0E0E12),
    onBackground = Color(0xFFF5F5F7),
    surface = Color(0xFF17171D),
    onSurface = Color(0xFFF5F5F7),
    surfaceVariant = Color(0xFF262630),
    onSurfaceVariant = Color(0xFFD7D5DF),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF3D0007)
)

private val AccessibleTypography = Typography(
    headlineSmall = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 17.sp, lineHeight = 25.sp),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun InstaReaderTheme(
    darkTheme: Boolean,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = AccessibleTypography,
        content = content
    )
}

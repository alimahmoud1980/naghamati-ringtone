package com.naghamati.ringtone.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object StudioColors {
    val Background = Color(0xFF0D1318)
    val Surface = Color(0xFF151E26)
    val SurfaceElevated = Color(0xFF1C2833)
    val SurfaceOutline = Color(0xFF283746)
    val Primary = Color(0xFF10B981)
    val PrimaryDark = Color(0xFF059669)
    val PrimaryContainer = Color(0xFF0B3529)
    val Accent = Color(0xFFF59E0B)
    val AccentSoft = Color(0x33F59E0B)
    val WaveformInactive = Color(0xFF334155)
    val WaveformActive = Color(0xFF10B981)
    val WaveformActivePeak = Color(0xFF34D399)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
    val Error = Color(0xFFF87171)
    val ErrorContainer = Color(0xFF3B181A)
}

private val StudioColorScheme = darkColorScheme(
    primary = StudioColors.Primary,
    onPrimary = Color(0xFF042218),
    primaryContainer = StudioColors.PrimaryContainer,
    onPrimaryContainer = Color(0xFF6EE7B7),
    secondary = StudioColors.Accent,
    onSecondary = Color(0xFF241602),
    background = StudioColors.Background,
    onBackground = StudioColors.TextPrimary,
    surface = StudioColors.Surface,
    onSurface = StudioColors.TextPrimary,
    surfaceVariant = StudioColors.SurfaceElevated,
    onSurfaceVariant = StudioColors.TextSecondary,
    outline = StudioColors.SurfaceOutline,
    error = StudioColors.Error,
    errorContainer = StudioColors.ErrorContainer,
    onErrorContainer = Color(0xFFFECACA)
)

private val StudioTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 30.sp
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 20.sp
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 16.sp
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 16.sp
    )
)

@Composable
fun NaghamatiTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = StudioColorScheme,
        typography = StudioTypography,
        content = content
    )
}

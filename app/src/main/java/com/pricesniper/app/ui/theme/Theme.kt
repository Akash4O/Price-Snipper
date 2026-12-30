package com.pricesniper.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object SniperColors {
    val Background = Color(0xFF0B0E14)
    val Surface = Color(0xFF151A23)
    val SurfaceElevated = Color(0xFF1B2230)
    val Border = Color(0xFF232A38)
    val Emerald = Color(0xFF10B981)
    val EmeraldContainer = Color(0xFF0B2D23)
    val Amber = Color(0xFFF59E0B)
    val AmberContainer = Color(0xFF33240B)
    val Crimson = Color(0xFFEF4444)
    val CrimsonContainer = Color(0xFF341418)
    val ElectricBlue = Color(0xFF3B82F6)
    val BlueContainer = Color(0xFF132544)
    val TextPrimary = Color(0xFFF3F4F6)
    val TextSecondary = Color(0xFF9CA3AF)
    val TextMuted = Color(0xFF6B7280)
}

private val SniperDarkColorScheme = darkColorScheme(
    primary = SniperColors.ElectricBlue,
    onPrimary = Color.White,
    primaryContainer = SniperColors.BlueContainer,
    onPrimaryContainer = Color(0xFFBFDBFE),
    secondary = SniperColors.Emerald,
    onSecondary = Color(0xFF04241A),
    secondaryContainer = SniperColors.EmeraldContainer,
    onSecondaryContainer = SniperColors.Emerald,
    tertiary = SniperColors.Amber,
    onTertiary = Color(0xFF291A02),
    tertiaryContainer = SniperColors.AmberContainer,
    onTertiaryContainer = SniperColors.Amber,
    error = SniperColors.Crimson,
    onError = Color.White,
    errorContainer = SniperColors.CrimsonContainer,
    onErrorContainer = Color(0xFFFECACA),
    background = SniperColors.Background,
    onBackground = SniperColors.TextPrimary,
    surface = SniperColors.Surface,
    onSurface = SniperColors.TextPrimary,
    surfaceVariant = SniperColors.SurfaceElevated,
    onSurfaceVariant = SniperColors.TextSecondary,
    outline = SniperColors.Border,
    outlineVariant = SniperColors.Border
)

private val SniperTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 19.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.4.sp
    )
)

@Composable
fun PriceSniperTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SniperDarkColorScheme,
        typography = SniperTypography,
        content = content
    )
}

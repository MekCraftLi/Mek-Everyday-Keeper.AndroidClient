package com.mekcraft.everydaykeeper.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Warm Paper & Architectural Instrument Light Theme.
 * Designed against AI dark-SaaS clichés: warm stone canvas (#F6F5F1),
 * crisp paper sheets (#FFFFFF), charcoal ink (#1C1B18), and restrained pine accent (#1B5E4B).
 */
object KeeperColors {
    val Canvas = Color(0xFFF6F5F1)
    val Surface = Color(0xFFFFFFFF)
    val SurfaceElevated = Color(0xFFEFECE6)
    val Border = Color(0xFFE5E2DA)
    val BorderSubtle = Color(0xFFECEAE3)

    val TextPrimary = Color(0xFF1C1B18)
    val TextSecondary = Color(0xFF57534E)
    val TextMuted = Color(0xFF8A847C)

    // Primary architectural accent: Deep Pine Ink
    val Primary = Color(0xFF1B5E4B)
    val PrimarySoft = Color(0xFFE6F1ED)
    val OnPrimary = Color(0xFFFFFFFF)

    // Semantic accents (calibrated for AA/AAA legibility on light paper)
    val Emerald = Color(0xFF1B5E4B)
    val EmeraldSoft = Color(0xFFE6F1ED)
    val Amber = Color(0xFFB45309)
    val AmberSoft = Color(0xFFFEF3E2)
    val Rose = Color(0xFFB9382C)
    val RoseSoft = Color(0xFFFCECEB)
    val Cyan = Color(0xFF2F5D8C)
    val CyanSoft = Color(0xFFEAF1F8)

    // Semantic alias kept for existing callers (mapped to architectural pine, zero purple slop)
    val Indigo = Primary
}

private val WarmPaperLightColorScheme = lightColorScheme(
    primary = KeeperColors.Primary,
    onPrimary = KeeperColors.OnPrimary,
    primaryContainer = KeeperColors.PrimarySoft,
    onPrimaryContainer = KeeperColors.Primary,
    secondary = KeeperColors.Cyan,
    onSecondary = Color.White,
    secondaryContainer = KeeperColors.CyanSoft,
    onSecondaryContainer = KeeperColors.Cyan,
    tertiary = KeeperColors.Amber,
    onTertiary = Color.White,
    tertiaryContainer = KeeperColors.AmberSoft,
    onTertiaryContainer = KeeperColors.Amber,
    background = KeeperColors.Canvas,
    onBackground = KeeperColors.TextPrimary,
    surface = KeeperColors.Surface,
    onSurface = KeeperColors.TextPrimary,
    surfaceVariant = KeeperColors.SurfaceElevated,
    onSurfaceVariant = KeeperColors.TextSecondary,
    outline = KeeperColors.Border,
    outlineVariant = KeeperColors.BorderSubtle,
    error = KeeperColors.Rose,
    onError = Color.White,
    errorContainer = KeeperColors.RoseSoft,
    onErrorContainer = KeeperColors.Rose,
)

private val KeeperTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.4).sp,
        color = KeeperColors.TextPrimary,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
        color = KeeperColors.TextPrimary,
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
        color = KeeperColors.TextPrimary,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
        color = KeeperColors.TextPrimary,
    ),
    bodySmall = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal,
        color = KeeperColors.TextSecondary,
    ),
    labelLarge = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
        color = KeeperColors.TextPrimary,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
        color = KeeperColors.TextSecondary,
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Normal,
        fontFeatureSettings = "tnum",
        color = KeeperColors.TextMuted,
    ),
)

@Composable
fun KeeperTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = WarmPaperLightColorScheme,
        typography = KeeperTypography,
        content = content,
    )
}

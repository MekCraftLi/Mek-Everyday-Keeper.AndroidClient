package com.mekcraft.everydaykeeper.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object KeeperColors {
    val Canvas = Color(0xFF09090B)
    val Surface = Color(0xFF111114)
    val SurfaceElevated = Color(0xFF18181C)
    val Border = Color(0xFF27272A)
    val TextPrimary = Color(0xFFF4F4F5)
    val TextSecondary = Color(0xFFA1A1AA)
    val TextMuted = Color(0xFF71717A)

    val Indigo = Color(0xFF6366F1)
    val Emerald = Color(0xFF10B981)
    val Amber = Color(0xFFF59E0B)
    val Rose = Color(0xFFF43F5E)
    val Cyan = Color(0xFF06B6D4)
}

private val ObsidianColorScheme = darkColorScheme(
    primary = KeeperColors.Indigo,
    onPrimary = Color.White,
    secondary = KeeperColors.Emerald,
    onSecondary = Color(0xFF052E16),
    tertiary = KeeperColors.Amber,
    background = KeeperColors.Canvas,
    onBackground = KeeperColors.TextPrimary,
    surface = KeeperColors.Surface,
    onSurface = KeeperColors.TextPrimary,
    surfaceVariant = KeeperColors.SurfaceElevated,
    onSurfaceVariant = KeeperColors.TextSecondary,
    outline = KeeperColors.Border,
    error = KeeperColors.Rose,
)

@Composable
fun KeeperTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ObsidianColorScheme,
        content = content,
    )
}

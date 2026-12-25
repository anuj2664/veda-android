package com.friday.jarvis2.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object JarvisColors {
    val VoidBg = Color(0xFF050911)
    val GlassSurface = Color(0xCC0A1424)
    val CyanBorder = Color(0x3322D3EE)
    val ArcCyan = Color(0xFF22D3EE)
    val IceBlue = Color(0xFF7DD3FC)
    val EmeraldOk = Color(0xFF10B981)
    val AmberWarn = Color(0xFFF59E0B)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextMuted = Color(0xFF94A3B8)
}

private val JarvisDarkScheme = darkColorScheme(
    primary = JarvisColors.ArcCyan,
    secondary = JarvisColors.IceBlue,
    background = JarvisColors.VoidBg,
    surface = JarvisColors.GlassSurface,
    onPrimary = Color(0xFF020617),
    onBackground = JarvisColors.TextPrimary,
    onSurface = JarvisColors.TextPrimary
)

@Composable
fun JarvisTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = JarvisDarkScheme,
        content = content
    )
}

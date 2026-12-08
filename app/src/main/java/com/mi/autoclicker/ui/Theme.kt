package com.mi.autoclicker.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val MiDarkColors = darkColorScheme(
    primary = Color(0xFFFF6900),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3D2210),
    onPrimaryContainer = Color(0xFFFFDBCA),
    secondary = Color(0xFF00E5FF),
    onSecondary = Color(0xFF00363D),
    tertiary = Color(0xFF00E676),
    background = Color(0xFF111318),
    onBackground = Color(0xFFEAECEF),
    surface = Color(0xFF1B1E26),
    onSurface = Color(0xFFEAECEF),
    surfaceVariant = Color(0xFF252A34),
    onSurfaceVariant = Color(0xFFB0B8C4)
)

@Composable
fun MiAutoClickerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MiDarkColors,
        content = content
    )
}

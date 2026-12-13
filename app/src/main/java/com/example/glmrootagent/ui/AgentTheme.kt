package com.example.glmrootagent.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// 豆包风格浅色配色
val BgDeep = Color(0xFFFFFFFF)
val BgPanel = Color(0xFFF7F8FA)
val BgElevated = Color(0xFFF2F3F5)
val BorderSoft = Color(0xFFE5E6EB)
val Accent = Color(0xFF3370FF)
val AccentSoft = Color(0xFFE8EFFF)
val TextPrimary = Color(0xFF1D2129)
val TextSecondary = Color(0xFF86909C)
val Danger = Color(0xFFF53F3F)
val Success = Color(0xFF00B42A)
val BgChat = Color(0xFFF5F6F7)

private val DoubaoColors = lightColorScheme(
    primary = Accent,
    onPrimary = Color.White,
    primaryContainer = AccentSoft,
    onPrimaryContainer = Accent,
    secondary = AccentSoft,
    onSecondary = Accent,
    background = BgDeep,
    onBackground = TextPrimary,
    surface = BgDeep,
    onSurface = TextPrimary,
    surfaceVariant = BgElevated,
    onSurfaceVariant = TextSecondary,
    outline = BorderSoft,
    outlineVariant = BorderSoft,
    error = Danger
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF5B8CFF),
    onPrimary = Color.White,
    background = Color(0xFF0E1116),
    onBackground = Color(0xFFE8ECF3),
    surface = Color(0xFF171C24),
    onSurface = Color(0xFFE8ECF3),
    surfaceVariant = Color(0xFF222936),
    onSurfaceVariant = Color(0xFF9AA7B8),
    outline = Color(0xFF2E3744),
    error = Color(0xFFE5636E)
)

@Composable
fun AgentTheme(
    dark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (dark) DarkColors else DoubaoColors,
        content = content
    )
}

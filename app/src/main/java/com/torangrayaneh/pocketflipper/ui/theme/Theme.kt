package com.torangrayaneh.pocketflipper.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = Mint,
    onPrimary = Color(0xFF0A1208),
    primaryContainer = MintDark,
    onPrimaryContainer = Mint,
    secondary = Orange,
    onSecondary = Color(0xFF1A0C00),
    secondaryContainer = OrangeDark,
    onSecondaryContainer = Orange,
    tertiary = CategoryWifi,
    background = Ink,
    onBackground = TextPrimary,
    surface = Panel,
    onSurface = TextPrimary,
    surfaceVariant = PanelElevated,
    onSurfaceVariant = TextSecondary,
    error = StatusError,
    onError = Color.White,
    outline = TextTertiary,
    outlineVariant = Color(0xFF2A3A38)
)

@Composable
fun PocketFlipperTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = AppTypography,
        content = content
    )
}

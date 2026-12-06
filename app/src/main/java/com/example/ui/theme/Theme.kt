package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val MubasherDarkColorScheme =
  darkColorScheme(
    primary = BroadcastAccentWhite,
    onPrimary = Color(0xFF090A0D),
    primaryContainer = BroadcastCardFocused,
    onPrimaryContainer = BroadcastTextPrimary,
    secondary = BroadcastSurfaceElevated,
    onSecondary = BroadcastTextPrimary,
    background = BroadcastBackground,
    onBackground = BroadcastTextPrimary,
    surface = BroadcastSurface,
    onSurface = BroadcastTextPrimary,
    surfaceVariant = BroadcastSurfaceElevated,
    onSurfaceVariant = BroadcastTextSecondary,
    outline = BroadcastBorder,
  )

@Composable
fun MubasherTvTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = MubasherDarkColorScheme,
    typography = MubasherTypography,
    content = content,
  )
}

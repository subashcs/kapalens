package com.pagetoon.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Ink = Color(0xFF17130F)
val Paper = Color(0xFFFFF8E8)
val Desk = Color(0xFFEFE4CB)
val Red = Color(0xFFC92A2D)
val Yellow = Color(0xFFFFC928)

/** Always light: the app is a sheet of paper, and art is judged against it. */
@Composable
fun PagetoonTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = lightColorScheme(
        primary = Red, onPrimary = Color.White, primaryContainer = Yellow, onPrimaryContainer = Ink,
        secondary = Ink, onSecondary = Paper, secondaryContainer = Yellow, onSecondaryContainer = Ink,
        background = Paper, onBackground = Ink, surface = Paper, onSurface = Ink,
        surfaceVariant = Desk, onSurfaceVariant = Color(0xFF574C3B), outline = Ink,
        surfaceContainer = Paper, surfaceContainerHigh = Paper, surfaceContainerHighest = Desk,
        inverseSurface = Ink, inverseOnSurface = Paper, inversePrimary = Yellow,
    ),
    content = content,
)

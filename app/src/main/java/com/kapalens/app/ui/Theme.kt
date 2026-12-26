package com.kapalens.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Neutral greys around the photo, so they do not tint how its colours look. */
val Bench = Color(0xFF242628)
val Tray = Color(0xFF313437)
val Edge = Color(0xFF52575B)
val Chalk = Color(0xFFF1F2F2)
val Dim = Color(0xFFB4BABE)

/** The amber of a darkroom safelight. Marks what is selected or in use, and nothing else. */
val Safelight = Color(0xFFFFAE45)

@Composable
fun KapalensTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        primary = Safelight, onPrimary = Bench, primaryContainer = Safelight, onPrimaryContainer = Bench,
        secondary = Chalk, onSecondary = Bench, secondaryContainer = Edge, onSecondaryContainer = Chalk,
        background = Bench, onBackground = Chalk, surface = Bench, onSurface = Chalk,
        surfaceVariant = Tray, onSurfaceVariant = Dim, outline = Edge,
        surfaceContainer = Tray, surfaceContainerHigh = Tray, surfaceContainerHighest = Edge,
        inverseSurface = Chalk, inverseOnSurface = Bench, inversePrimary = Color(0xFF8A5200),
    ),
    content = content,
)

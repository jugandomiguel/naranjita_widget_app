package com.miguel.parejawidget.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val Orange = Color(0xFFF47D31)
private val Ink = Color(0xFF2D2A45)
private val Cream = Color(0xFFFFF8F0)
private val Peach = Color(0xFFFFE3CC)
private val Sand = Color(0xFFFBEEDF)

private val colors = lightColorScheme(
    primary = Orange, onPrimary = Color.White,
    primaryContainer = Peach, onPrimaryContainer = Ink,
    secondary = Ink, onSecondary = Color.White,
    secondaryContainer = Peach, onSecondaryContainer = Ink,
    background = Cream, onBackground = Ink,
    surface = Cream, onSurface = Ink,
    surfaceVariant = Sand, onSurfaceVariant = Color(0xFF65617A),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color.White, surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Sand,
    outline = Color(0xFFD9C3AE), outlineVariant = Color(0xFFEEDFD0),
)

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp), small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(24.dp), large = RoundedCornerShape(28.dp), extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun NaranjitaTheme(content: @Composable () -> Unit) = MaterialTheme(colors, shapes, content = content)

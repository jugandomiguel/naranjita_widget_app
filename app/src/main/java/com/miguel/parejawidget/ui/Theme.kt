package com.miguel.parejawidget.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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

private val Night = Color(0xFF1C1A29)
private val Milk = Color(0xFFF4EFE9)
private val Cocoa = Color(0xFF5A3418)

// En oscuro las sombras casi no se ven: lo flotante se distingue por ser más claro que el fondo.
private val darkColors = darkColorScheme(
    primary = Orange, onPrimary = Color.White,
    primaryContainer = Cocoa, onPrimaryContainer = Peach,
    secondary = Color(0xFFC9C5E8), onSecondary = Night,
    secondaryContainer = Cocoa, onSecondaryContainer = Peach,
    background = Night, onBackground = Milk,
    surface = Night, onSurface = Milk,
    surfaceVariant = Color(0xFF2F2B40), onSurfaceVariant = Color(0xFFC5C0D6),
    surfaceContainerLowest = Color(0xFF17151F), surfaceContainerLow = Color(0xFF252235),
    surfaceContainer = Color(0xFF2B283C), surfaceContainerHigh = Color(0xFF322F45),
    surfaceContainerHighest = Color(0xFF3A3650),
    outline = Color(0xFF8A7D72), outlineVariant = Color(0xFF433E52),
)

enum class ThemeMode(val id: String, val label: String) {
    SYSTEM("system", "Sistema"), LIGHT("light", "Claro"), DARK("dark", "Oscuro");

    companion object {
        fun of(id: String) = entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

/** El tema elegido en Ajustes; es estado de Compose para que cambie al instante. */
var themeMode by mutableStateOf(ThemeMode.SYSTEM)

@Composable
fun isDark() = when (themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp), small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(24.dp), large = RoundedCornerShape(28.dp), extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun NaranjitaTheme(content: @Composable () -> Unit) = MaterialTheme(if (isDark()) darkColors else colors, shapes, content = content)

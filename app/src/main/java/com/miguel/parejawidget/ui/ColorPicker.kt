package com.miguel.parejawidget.ui

import android.graphics.Color.HSVToColor
import android.graphics.Color.colorToHSV
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.miguel.parejawidget.R
import com.miguel.parejawidget.data.parseHex
import com.miguel.parejawidget.data.toHex

val PALETTE = listOf(
    // Básicos y grises
    0xFF000000, 0xFF424242, 0xFF757575, 0xFFBDBDBD, 0xFFFFFFFF, 0xFF795548, 0xFF4E342E, 0xFF1A237E,
    // Vivos
    0xFFF44336, 0xFFE91E63, 0xFF9C27B0, 0xFF3F51B5, 0xFF03A9F4, 0xFF4CAF50, 0xFFFFEB3B, 0xFFFF9800,
    // Pasteles
    0xFFFFCDD2, 0xFFF8BBD0, 0xFFE1BEE7, 0xFFC5CAE9, 0xFFB3E5FC, 0xFFC8E6C9, 0xFFFFF9C4, 0xFFFFE0B2,
    // Piel y tierra
    0xFFFFDBC4, 0xFFF1C27D, 0xFFE0AC69, 0xFFC68642, 0xFF8D5524, 0xFF5C3317, 0xFF00796B, 0xFF880E4F,
).map { it.toInt() }

/** Los colores de partida, hasta que se elijan otros. */
val DEFAULT_COLORS = listOf(9, 0, 4, 8, 15, 14, 13, 12).map { PALETTE[it] }

@Composable
fun ColorDot(color: Int, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(if (selected) 40.dp else 30.dp).clip(CircleShape).background(Color(color))
            .border(1.dp, Color.Gray, CircleShape).clickable(onClick = onClick),
    )
}

@Composable
fun ToolButton(@DrawableRes icon: Int, label: String, active: Boolean, onClick: () -> Unit) {
    FilledTonalIconButton(
        onClick,
        colors = if (active) IconButtonDefaults.filledIconButtonColors() else IconButtonDefaults.filledTonalIconButtonColors(),
    ) { Icon(painterResource(icon), label, Modifier.size(22.dp)) }
}

/** Fila rápida: paleta completa, cuentagotas y los últimos colores. */
@Composable
fun ColorBar(selected: Int, recent: List<Int>, picking: Boolean, onPalette: () -> Unit, onDropper: () -> Unit, onPick: (Int) -> Unit) {
    Row(Modifier.height(48.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        ToolButton(R.drawable.ic_palette, "Más colores", false, onPalette)
        ToolButton(R.drawable.ic_dropper, "Cuentagotas", picking, onDropper)
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            recent.forEach { ColorDot(it, it == selected) { onPick(it) } }
        }
    }
}

/** Paleta y selector libre. Sin [translucent] el color sale siempre opaco (p. ej. el fondo). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ColorSheet(initial: Int, translucent: Boolean, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val start = remember { FloatArray(3).also { colorToHSV(initial, it) } }
    // El tono se guarda aparte: sacado del color se perdería al pasar por el negro o el gris.
    var hue by remember { mutableFloatStateOf(start[0]) }
    var saturation by remember { mutableFloatStateOf(start[1]) }
    var value by remember { mutableFloatStateOf(start[2]) }
    var alpha by remember { mutableFloatStateOf(if (translucent) android.graphics.Color.alpha(initial) / 255f else 1f) }
    fun hsv(a: Float, s: Float = saturation, v: Float = value) = HSVToColor((a * 255).toInt(), floatArrayOf(hue, s, v))
    // El color exacto (el de partida o el escrito): pasando por tono y saturación podría variar en una unidad.
    var exact by remember { mutableStateOf<Int?>(initial) }
    var typed by remember { mutableStateOf<String?>(null) } // lo que se está escribiendo en el código
    val current = exact?.let { (it and 0xFFFFFF) or ((alpha * 255).toInt() shl 24) } ?: hsv(alpha)
    fun dragged() { exact = null; typed = null }

    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PALETTE.chunked(8).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    row.forEach { ColorDot(it, false) { onPick(it) } }
                }
            }
            Track(
                Modifier.height(160.dp), saturation, 1 - value,
                listOf(
                    Brush.horizontalGradient(listOf(Color.White, Color(hsv(1f, 1f, 1f)))),
                    Brush.verticalGradient(listOf(Color.Transparent, Color.Black)),
                ),
            ) { x, y -> saturation = x; value = 1 - y; dragged() }
            Track(
                Modifier.height(28.dp), hue / 360f, 0.5f,
                listOf(Brush.horizontalGradient((0..6).map { Color(HSVToColor(floatArrayOf(it * 60f, 1f, 1f))) })),
            ) { x, _ -> hue = x * 360f; dragged() }
            if (translucent) Track(
                Modifier.height(28.dp), alpha, 0.5f,
                listOf(Brush.horizontalGradient(listOf(Color(hsv(0f)), Color(hsv(1f))))),
            ) { x, _ -> alpha = x.coerceAtLeast(0.1f) } // del todo transparente no pintaría nada
            OutlinedTextField(
                typed ?: toHex(current),
                { text ->
                    typed = text.removePrefix("#").filter { it.digitToIntOrNull(16) != null }.take(6).uppercase()
                    parseHex(typed.orEmpty())?.let { color ->
                        val hsvOf = FloatArray(3).also { colorToHSV(color, it) }
                        hue = hsvOf[0]; saturation = hsvOf[1]; value = hsvOf[2]
                        exact = color
                    }
                },
                label = { Text("Código hex") }, prefix = { Text("#") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ColorDot(current, true) { onPick(current) }
                if (translucent) Text("Opacidad ${(alpha * 100).toInt()} %", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.weight(1f))
                Button({ onPick(current) }) { Text("Usar este color") }
            }
        }
    }
}

/** Zona en la que se arrastra el dedo; [x] e [y] van de 0 a 1. */
@Composable
private fun Track(modifier: Modifier, x: Float, y: Float, layers: List<Brush>, onMove: (Float, Float) -> Unit) {
    val move by rememberUpdatedState(onMove)
    Canvas(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pointerInput(Unit) {
            awaitEachGesture {
                var change = awaitFirstDown()
                while (change.pressed) {
                    move((change.position.x / size.width).coerceIn(0f, 1f), (change.position.y / size.height).coerceIn(0f, 1f))
                    change.consume() // para que no se arrastre la hoja
                    change = awaitPointerEvent().changes.firstOrNull { it.id == change.id } ?: break
                }
            }
        },
    ) {
        layers.forEach { drawRect(it) }
        val radius = 10.dp.toPx()
        val at = Offset((x * size.width).coerceIn(radius, size.width - radius), (y * size.height).coerceIn(radius, size.height - radius))
        drawCircle(Color.Black, radius, at, style = Stroke(4.dp.toPx()))
        drawCircle(Color.White, radius, at, style = Stroke(2.dp.toPx()))
    }
}

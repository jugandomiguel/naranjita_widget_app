package com.miguel.parejawidget.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.miguel.parejawidget.R
import com.miguel.parejawidget.data.*

/**
 * Escribe un texto nuevo o cambia uno puesto: letras, fuente, color y adorno. De [initial] se conservan el sitio,
 * el tamaño y el giro.
 */
@Composable
fun TextDialog(initial: Sticker, colors: List<Int>, onDismiss: () -> Unit, onDone: (Sticker) -> Unit) {
    val ctx = LocalContext.current
    var draft by remember { mutableStateOf(initial) }
    var picking by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Escribir") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Se ve con el mismo pintado que en el lienzo, sobre gris para que se lea cualquier color.
                Canvas(Modifier.fillMaxWidth().height(96.dp).clip(MaterialTheme.shapes.medium).background(Color(0xFF9E9E9E))) {
                    val sample = draft.copy(text = draft.text.trim().ifEmpty { "Hola" }, x = 0f, y = 0f, size = 100f, angle = 0f)
                    val (width, height) = textBox(sample)
                    val scale = minOf(size.width * 0.82f / width, size.height * 0.75f / height, size.height * 0.4f / 100f)
                    drawIntoCanvas {
                        val canvas = it.nativeCanvas
                        canvas.save()
                        canvas.translate(size.width / 2, size.height / 2)
                        canvas.scale(scale, scale)
                        Drawing().drawLayer(canvas, sample)
                        canvas.restore()
                    }
                }
                OutlinedTextField(draft.text, { draft = draft.copy(text = it) }, Modifier.fillMaxWidth(), maxLines = 4)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextFont.entries.forEach { font ->
                        val family = remember(font) { font.res?.let { FontFamily(Font(it)) } ?: FontFamily.Default }
                        FilterChip(
                            draft.font == font,
                            { draft = draft.copy(font = font, typeface = font.res?.let { ctx.resources.getFont(it) }) },
                            { Text(font.label, fontFamily = family) },
                        )
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Decor.entries.forEach { decor ->
                        FilterChip(draft.decor == decor, { draft = draft.copy(decor = decor) }, { Text(decor.label) })
                    }
                }
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).height(48.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    ToolButton(R.drawable.ic_palette, "Más colores", false) { picking = true }
                    val shown = if (draft.color in colors) colors else listOf(draft.color) + colors
                    shown.forEach { ColorDot(it, it == draft.color) { draft = draft.copy(color = it) } }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = draft.text.isNotBlank(), onClick = { onDone(draft.copy(text = draft.text.trim())) }) {
                Text(if (initial.text.isEmpty()) "Poner" else "Guardar")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
    if (picking) ColorSheet(draft.color, translucent = false, onDismiss = { picking = false }) {
        draft = draft.copy(color = it)
        picking = false
    }
}

package com.miguel.parejawidget.ui

import android.graphics.Bitmap
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.miguel.parejawidget.R
import com.miguel.parejawidget.data.Crop
import kotlin.math.abs
import kotlin.math.roundToInt

enum class PhotoAction(@DrawableRes val icon: Int, val label: String) {
    CROP(R.drawable.ic_crop, "Recortar"),
    FLIP(R.drawable.ic_flip, "Voltear"),
    DUPLICATE(R.drawable.ic_duplicate, "Duplicar"),
    FRONT(R.drawable.ic_front, "Al frente"),
    DELETE(R.drawable.ic_delete, "Borrar"),
}

/** La fila de opciones de una foto. */
@Composable
fun PhotoMenu(onPick: (PhotoAction) -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, shadowElevation = 6.dp, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.padding(4.dp)) {
            PhotoAction.entries.forEach {
                Column(
                    Modifier.clickable { onPick(it) }.width(62.dp).padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(painterResource(it.icon), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(it.label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }
    }
}

/** La foto entera con un marco que se arrastra. [initial] y lo que devuelve [onDone] son de la imagen original. */
@Composable
fun CropDialog(image: Bitmap, initial: Crop, flipped: Boolean, onCancel: () -> Unit, onDone: (Crop) -> Unit) {
    // El marco se mueve sobre lo que se ve, que puede estar en espejo.
    var crop by remember { mutableStateOf(if (flipped) initial.mirrored() else initial) }
    val picture = remember(image) { image.asImageBitmap() }

    /** Dónde cae la foto dentro de un área de [area] píxeles, dejando [margin] alrededor. */
    fun place(area: Size, margin: Float): Rect {
        val scale = minOf((area.width - margin * 2) / image.width, (area.height - margin * 2) / image.height)
        val size = Size(image.width * scale, image.height * scale)
        return Rect(Offset((area.width - size.width) / 2, (area.height - size.height) / 2), size)
    }

    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
            Column(Modifier.padding(12.dp)) {
                Text("Recortar", style = MaterialTheme.typography.titleMedium)
                // El margen lateral evita que arrastrar un borde dispare el gesto «atrás» del sistema.
                Canvas(Modifier.fillMaxWidth().weight(1f).pointerInput(image) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val box = place(Size(size.width.toFloat(), size.height.toFloat()), 28.dp.toPx())
                        val reach = 28.dp.toPx()
                        val p = down.position
                        val l = box.left + crop.left * box.width
                        val r = box.left + crop.right * box.width
                        val t = box.top + crop.top * box.height
                        val b = box.top + crop.bottom * box.height
                        val inX = p.x in (l - reach)..(r + reach)
                        val inY = p.y in (t - reach)..(b + reach)
                        val left = inY && abs(p.x - l) <= reach && abs(p.x - l) <= abs(p.x - r)
                        val right = inY && !left && abs(p.x - r) <= reach
                        val top = inX && abs(p.y - t) <= reach && abs(p.y - t) <= abs(p.y - b)
                        val bottom = inX && !top && abs(p.y - b) <= reach
                        // Por dentro, lejos de los lados, se mueve el marco entero.
                        val move = !(left || right || top || bottom) && inX && inY
                        val start = crop
                        var change = down
                        while (change.pressed) {
                            change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            val drag = change.position - down.position
                            crop = start.drag(
                                drag.x / box.width, drag.y / box.height,
                                left || move, top || move, right || move, bottom || move,
                            )
                            change.consume()
                        }
                    }
                }) {
                    val box = place(size, 28.dp.toPx())
                    scale(if (flipped) -1f else 1f, 1f, box.center) {
                        drawImage(
                            picture, dstOffset = IntOffset(box.left.roundToInt(), box.top.roundToInt()),
                            dstSize = IntSize(box.width.roundToInt(), box.height.roundToInt()),
                        )
                    }
                    val frame = Rect(
                        box.left + crop.left * box.width, box.top + crop.top * box.height,
                        box.left + crop.right * box.width, box.top + crop.bottom * box.height,
                    )
                    val shade = Color(0xAA000000)
                    drawRect(shade, box.topLeft, Size(box.width, frame.top - box.top))
                    drawRect(shade, Offset(box.left, frame.bottom), Size(box.width, box.bottom - frame.bottom))
                    drawRect(shade, Offset(box.left, frame.top), Size(frame.left - box.left, frame.height))
                    drawRect(shade, Offset(frame.right, frame.top), Size(box.right - frame.right, frame.height))
                    drawRect(Color.White, frame.topLeft, frame.size, style = Stroke(2.dp.toPx()))
                    listOf(frame.topLeft, frame.topRight, frame.bottomLeft, frame.bottomRight)
                        .forEach { drawCircle(Color.White, 9.dp.toPx(), it) }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onCancel) { Text("Cancelar") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { crop = Crop() }) { Text("Toda la foto") }
                    Button(onClick = { onDone(if (flipped) crop.mirrored() else crop) }) { Text("Listo") }
                }
            }
        }
    }
}

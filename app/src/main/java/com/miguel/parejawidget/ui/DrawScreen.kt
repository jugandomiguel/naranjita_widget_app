package com.miguel.parejawidget.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.data.*
import com.miguel.parejawidget.work.Scheduler
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val COLORS = listOf(
    Color.Black, Color.White, Color(0xFFE91E63), Color(0xFFF44336), Color(0xFFFF9800), Color(0xFFFFEB3B),
    Color(0xFF4CAF50), Color(0xFF03A9F4), Color(0xFF3F51B5), Color(0xFF9C27B0), Color(0xFF795548),
).map { it.toArgb() }
private val EMOJIS = listOf("❤️", "😘", "🥰", "😂", "😍", "🥺", "😴", "🤗", "😎", "🙈", "🌹", "🍊", "🔥", "✨", "🎉", "☕", "🍕", "🐶", "🐱", "🌙")

/** El dibujo en curso vive aquí para no perderse si Android recrea la pantalla (p. ej. al elegir una foto). */
object DrawSession {
    private var history = History(Drawing())
    private var version by mutableIntStateOf(0)

    val drawing: Drawing get() { version; return history.current }
    val canUndo: Boolean get() { version; return history.canUndo }
    fun start(photo: Bitmap? = null) { history = History(Drawing(photo = photo)); version++ }
    fun change(next: Drawing) { history.change(next); version++ }
    fun undo() { history.undo(); version++ }
}

private enum class Picker { TEXT, EMOJI, BACKGROUND }

@Composable
fun DrawScreen(store: Store, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var color by remember { mutableIntStateOf(COLORS[2]) }
    var width by remember { mutableFloatStateOf(18f) }
    var eraser by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<Drawing?>(null) } // lo que se está trazando o moviendo
    var dialog by remember { mutableStateOf<Picker?>(null) }
    var discard by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val drawing = DrawSession.drawing
    val shown = preview ?: drawing

    // Solo pregunta si hay algo que se perdería.
    fun close() = if (!DrawSession.canUndo) { DrawSession.start(); onClose() } else discard = true
    BackHandler { close() }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { loadPhoto(ctx, uri) } }
                .onSuccess { DrawSession.change(DrawSession.drawing.copy(photo = it)); error = "" }
                .onFailure { error = "No se pudo leer esa imagen" }
        }
    }

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { close() }) { Text("✕ Cerrar") }
            Spacer(Modifier.weight(1f))
            TextButton(enabled = DrawSession.canUndo, onClick = { DrawSession.undo() }) { Text("↶ Deshacer") }
            Button(enabled = !drawing.isEmpty && !sending, onClick = {
                sending = true
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { enqueueDrawing(ctx, drawing) } }
                        .onSuccess { store.lastSentTs = System.currentTimeMillis(); DrawSession.start(); onClose() }
                        .onFailure { error = "No se pudo preparar el dibujo: ${it.message}"; sending = false }
                }
            }) { Text("Enviar 💌") }
        }
        Canvas(
            Modifier.fillMaxWidth().aspectRatio(1f).clipToBounds().border(1.dp, Color.LightGray).pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val scale = size.width / CANVAS_SIZE
                    val base = DrawSession.drawing
                    val start = Point(down.position.x / scale, down.position.y / scale)
                    val hit = base.stickerAt(start.x, start.y)
                    down.consume()
                    if (hit != null) {
                        // Sobre un texto o emoji: un dedo lo mueve, dos lo agrandan y giran; fuera del lienzo se borra.
                        var sticker = base.stickers[hit]
                        var turn = sticker.angle // sin el imán, para que se pueda salir de la posición recta
                        do {
                            val event = awaitPointerEvent()
                            val pan = event.calculatePan()
                            val rotation = event.calculateRotation()
                            turn += rotation
                            sticker = sticker.copy(
                                angle = if (rotation == 0f) sticker.angle else snapAngle(turn) % 360f,
                                x = sticker.x + pan.x / scale, y = sticker.y + pan.y / scale,
                                size = (sticker.size * event.calculateZoom()).coerceIn(50f, 700f),
                            )
                            preview = base.withSticker(hit, sticker)
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                        val outside = sticker.x !in 0f..CANVAS_SIZE || sticker.y !in 0f..CANVAS_SIZE
                        DrawSession.change(base.withSticker(hit, sticker.takeUnless { outside }))
                    } else {
                        val points = mutableListOf(start)
                        fun traced() = base.copy(lines = base.lines + Line(points.toList(), color, if (eraser) width * 2 else width, eraser))
                        preview = traced()
                        do {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (change.pressed) {
                                points += Point(change.position.x / scale, change.position.y / scale)
                                preview = traced()
                            }
                            change.consume()
                        } while (change.pressed)
                        DrawSession.change(traced())
                    }
                    preview = null
                }
            },
        ) {
            drawIntoCanvas {
                val canvas = it.nativeCanvas
                canvas.save()
                canvas.scale(size.width / CANVAS_SIZE, size.width / CANVAS_SIZE)
                shown.render(canvas)
                canvas.restore()
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!eraser, { eraser = false }, { Text("✏️ Pincel") })
            FilterChip(eraser, { eraser = true }, { Text("🧽 Borrador") })
            AssistChip({ dialog = Picker.TEXT }, { Text("Aa Texto") })
            AssistChip({ dialog = Picker.EMOJI }, { Text("😀 Emoji") })
            AssistChip({ dialog = Picker.BACKGROUND }, { Text("🎨 Fondo") })
            AssistChip({ photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, { Text("🖼️ Foto") })
        }
        ColorRow(color) { color = it; eraser = false }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Grosor", style = MaterialTheme.typography.bodySmall)
            Slider(width, { width = it }, Modifier.weight(1f), valueRange = 4f..80f)
        }
        if (error.isNotEmpty()) Text(error, style = MaterialTheme.typography.bodySmall)
        else if (drawing.stickers.isNotEmpty()) Text(
            "Arrastra un texto o emoji para moverlo, agrándalo o gíralo con dos dedos, o sácalo del lienzo para borrarlo.",
            style = MaterialTheme.typography.bodySmall,
        )
    }

    fun addSticker(text: String, size: Float) {
        val current = DrawSession.drawing
        DrawSession.change(current.copy(stickers = current.stickers + Sticker(text, CANVAS_SIZE / 2, CANVAS_SIZE / 2, size, color)))
        dialog = null
    }
    when (dialog) {
        Picker.TEXT -> {
            var text by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text("Escribir") },
                text = { OutlinedTextField(text, { text = it }, singleLine = true) },
                confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { addSticker(text.trim(), 110f) }) { Text("Poner") } },
                dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancelar") } },
            )
        }
        Picker.EMOJI -> AlertDialog(
            onDismissRequest = { dialog = null },
            text = {
                Column {
                    EMOJIS.chunked(5).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            row.forEach { Text(it, Modifier.clickable { addSticker(it, 200f) }.padding(8.dp), style = MaterialTheme.typography.headlineMedium) }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text("Cancelar") } },
        )
        Picker.BACKGROUND -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Color de fondo") },
            text = { ColorRow(drawing.background) { DrawSession.change(DrawSession.drawing.copy(background = it, photo = null)); dialog = null } },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text("Cancelar") } },
        )
        null -> {}
    }
    if (discard) AlertDialog(
        onDismissRequest = { discard = false },
        title = { Text("¿Descartar el dibujo?") },
        confirmButton = { TextButton(onClick = { discard = false; DrawSession.start(); onClose() }) { Text("Descartar") } },
        dismissButton = { TextButton(onClick = { discard = false }) { Text("Seguir dibujando") } },
    )
}

@Composable
private fun ColorRow(selected: Int, onPick: (Int) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).height(44.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        COLORS.forEach {
            Box(
                Modifier.size(if (it == selected) 40.dp else 30.dp).clip(CircleShape).background(Color(it))
                    .border(1.dp, Color.Gray, CircleShape).clickable { onPick(it) },
            )
        }
    }
}

fun loadPhoto(ctx: Context, uri: Uri): Bitmap = LocalFiles.decodeScaled(ctx, uri, 2160)

/** Exporta el lienzo, lo guarda en Imágenes/Naranjita Notas y lo deja en el outbox. */
private fun enqueueDrawing(ctx: Context, drawing: Drawing) {
    val bitmap = Bitmap.createBitmap(CANVAS_SIZE.toInt(), CANVAS_SIZE.toInt(), Bitmap.Config.ARGB_8888)
    drawing.render(android.graphics.Canvas(bitmap))
    val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }.toByteArray()
    LocalFiles.saveDrawing(ctx, bytes, "naranjita_enviada_${System.currentTimeMillis()}.jpg")
    LocalFiles.saveSentThumb(ctx, bytes)
    val id = UUID.randomUUID().toString()
    val out = File(LocalFiles.outbox(ctx), "$id.draw").apply { writeBytes(bytes) }
    Scheduler.send(ctx, id, out.path)
}

package com.miguel.parejawidget.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.annotation.DrawableRes
import com.miguel.parejawidget.R
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.data.*
import com.miguel.parejawidget.work.Scheduler
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val STICKERS = listOf(
    R.drawable.sticker_feliz, R.drawable.sticker_enamorada, R.drawable.sticker_beso, R.drawable.sticker_guino,
    R.drawable.sticker_risa, R.drawable.sticker_triste, R.drawable.sticker_dormida, R.drawable.sticker_enojada,
    R.drawable.sticker_corazon, R.drawable.sticker_corazones, R.drawable.sticker_carta, R.drawable.sticker_flor,
    R.drawable.sticker_luna, R.drawable.sticker_sol, R.drawable.sticker_cafe, R.drawable.sticker_pizza,
    R.drawable.sticker_perro, R.drawable.sticker_gato, R.drawable.sticker_fuego, R.drawable.sticker_destellos,
)

/** El dibujo en curso vive aquí para no perderse si Android recrea la pantalla (p. ej. al elegir una foto). */
object DrawSession {
    private var history = History(Drawing())
    /** Se retoca una foto: lo que salga va como foto. Si no, es un dibujo. */
    var asPhoto = false
        private set
    /** La imagen tal como se eligió, para enviarla intacta si no se le hace nada. */
    var original: ByteArray? = null
        private set
    /** Recién tomada con la cámara: cerrar el editor la perdería. */
    var fromCamera = false
        private set
    private var version by mutableIntStateOf(0)
    /** Hay un dibujo en marcha; falso tras reiniciarse la app, hasta recuperar el borrador. */
    var active by mutableStateOf(false)
        private set
    /** Carpeta del borrador de este dibujo. */
    var draftId = UUID.randomUUID().toString()
        private set
    /** Viene de un borrador: ya tiene retoques aunque no haya nada que deshacer. */
    private var restored = false
    private var savedRevision = -1

    val drawing: Drawing get() { version; return history.current }
    val canUndo: Boolean get() { version; return history.canUndo }
    /** Tiene cambios que se perderían al cerrar. */
    val edited: Boolean get() = canUndo || restored
    val revision: Int get() = version

    fun start(photo: Bitmap? = null, asPhoto: Boolean = false, original: ByteArray? = null, fromCamera: Boolean = false) {
        val (width, height) = photo?.takeIf { asPhoto }?.let { canvasSize(it.width, it.height) } ?: (CANVAS_SIZE to CANVAS_SIZE)
        history = History(Drawing(photo = photo, width = width, height = height))
        this.asPhoto = asPhoto
        this.original = original
        this.fromCamera = fromCamera
        draftId = UUID.randomUUID().toString()
        restored = false
        savedRevision = -1
        active = true
        version++
    }

    /** Deja la sesión vacía (al cerrar, enviar o descartar). */
    fun clear() { start(); active = false }

    fun restore(id: String, loaded: Drafts.Loaded) {
        history = History(loaded.drawing)
        asPhoto = loaded.asPhoto
        original = loaded.original
        fromCamera = loaded.fromCamera
        draftId = id
        restored = true
        savedRevision = version
        active = true
        version++
    }

    /** Guarda el borrador si cambió desde la última vez; sin cambios, borra el que hubiera. Pesado: mejor fuera del hilo principal. */
    fun autosave(ctx: Context) {
        if (!active) return
        val rev = version
        if (rev == savedRevision) return
        val id = draftId
        if (!edited) Drafts.delete(ctx, id, final = false)
        else runCatching {
            val current = history.current
            val scale = 240f / maxOf(current.width, current.height)
            Drafts.save(ctx, id, current, asPhoto, fromCamera, original, current.toBitmap(scale))
        }.onFailure { android.util.Log.e("Drafts", "no se pudo guardar el borrador", it); return }
        savedRevision = rev
    }

    fun change(next: Drawing) { history.change(next); version++ }
    fun undo() { history.undo(); version++ }
}

private enum class Picker { TEXT, STICKER, COLOR, BACKGROUND, LAYERS }

@Composable
fun DrawScreen(store: Store, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var recent by remember { mutableStateOf(store.recentColors.ifEmpty { DEFAULT_COLORS }) }
    var color by remember { mutableIntStateOf(recent.first()) }
    var picking by remember { mutableStateOf(false) } // el cuentagotas está activo
    var loupe by remember { mutableStateOf<Pair<Offset, Int>?>(null) }
    var width by remember { mutableFloatStateOf(18f) }
    var eraser by remember { mutableStateOf(false) }
    var brush by remember { mutableStateOf(Brush.PEN) }
    var showBrushes by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<Drawing?>(null) } // lo que se está trazando o moviendo
    var dialog by remember { mutableStateOf<Picker?>(null) }
    var discard by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val fitted = remember { DrawSession.drawing.let { Viewport(width = it.width, height = it.height) } }
    var viewport by remember { mutableStateOf(fitted) }
    var selected by remember { mutableStateOf<Int?>(null) } // la foto con el menú abierto
    var cropping by remember { mutableStateOf<Int?>(null) }
    var editing by remember { mutableStateOf<Int?>(null) } // el texto que se está cambiando
    var lastText by remember { mutableStateOf(Sticker("", 0f, 0f, 110f)) } // para repetir fuente y adorno
    var zooming by remember { mutableStateOf(false) }
    val caches = remember { mutableMapOf<Int, StrokeCache>() } // una por capa de trazos
    val haptics = LocalHapticFeedback.current
    val drawing = DrawSession.drawing
    val shown = preview ?: drawing

    fun choose(picked: Int) {
        color = picked
        eraser = false
        recent = addRecent(recent, picked)
        store.recentColors = recent
    }

    val asPhoto = DrawSession.asPhoto
    // Solo pregunta si hay algo que se perdería.
    fun close() = if (!DrawSession.edited && !DrawSession.fromCamera) {
        Drafts.delete(ctx, DrawSession.draftId); DrawSession.clear(); onClose()
    } else discard = true
    // Guarda solo, sin esperar a cerrar: así no se pierde si Android cierra la app.
    val revision = DrawSession.revision
    LaunchedEffect(revision) {
        delay(800)
        withContext(Dispatchers.IO) { runCatching { DrawSession.autosave(ctx) } }
    }
    BackHandler { close() }
    BackHandler(selected != null) { selected = null }

    fun addSticker(sticker: Sticker) {
        DrawSession.change(DrawSession.drawing.add(sticker))
        dialog = null
        selected = null
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { LocalFiles.decodeScaled(ctx, uri, CANVAS_SIZE.toInt()) } }
                .onSuccess { addSticker(Sticker("", viewport.center.x, viewport.center.y, 700f, image = it, isPhoto = true)); error = "" }
                .onFailure { error = "No se pudo leer esa imagen" }
        }
    }

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { close() }) { ToolIcon(R.drawable.ic_close); Text("  Cerrar") }
            Spacer(Modifier.weight(1f))
            TextButton(enabled = DrawSession.canUndo, onClick = { selected = null; DrawSession.undo() }) { ToolIcon(R.drawable.ic_undo); Text("  Deshacer") }
            Button(enabled = !drawing.isEmpty && !sending, onClick = {
                sending = true
                scope.launch {
                    val untouched = DrawSession.original?.takeIf { !DrawSession.edited }
                    runCatching {
                        withContext(Dispatchers.IO) {
                            when {
                                untouched != null -> enqueuePhoto(ctx, untouched)
                                asPhoto -> {
                                    enqueuePhoto(ctx, drawing.toPhoto())
                                    // Después de encolar: si eso falla y se reintenta, no quedan dos copias.
                                    DrawSession.original?.takeIf { store.keepOriginalPhoto }?.let {
                                        runCatching { LocalFiles.saveOriginal(ctx, it, System.currentTimeMillis()) }
                                    }
                                }
                                else -> enqueueDrawing(ctx, drawing)
                            }
                            Drafts.delete(ctx, DrawSession.draftId)
                        }
                    }
                        .onSuccess { store.lastSentTs = System.currentTimeMillis(); DrawSession.clear(); onClose() }
                        .onFailure { error = "No se pudo preparar el envío: ${it.message}"; sending = false }
                }
            }) { ToolIcon(R.drawable.ic_send); Text("  Enviar") }
        }
        // El lienzo ocupa lo que dejen los botones, con la forma de la foto o cuadrado.
        Box(Modifier.fillMaxWidth().weight(1f), Alignment.Center) { Box(Modifier.aspectRatio(drawing.width / drawing.height)) {
            Canvas(
                Modifier.fillMaxSize().clipToBounds().border(1.dp, Color.LightGray).pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val side = size.width.toFloat()
                        val scale = viewport.scale(side)
                        val base = DrawSession.drawing
                        val start = viewport.toCanvas(down.position.x, down.position.y, side)
                        down.consume()
                        if (selected != null) {
                            // Con el menú abierto, tocar fuera solo lo cierra.
                            selected = null
                            do {
                                val event = awaitPointerEvent()
                                event.changes.forEach { it.consume() }
                            } while (event.changes.any { it.pressed })
                        } else if (picking) {
                            // Se lee del dibujo tal como se exporta, así que sirve también sobre la foto.
                            val bitmap = base.toBitmap()
                            var change = down
                            var picked = color
                            while (change.pressed) {
                                val at = viewport.toCanvas(change.position.x, change.position.y, side)
                                picked = bitmap.getPixel(
                                    at.x.toInt().coerceIn(0, bitmap.width - 1), at.y.toInt().coerceIn(0, bitmap.height - 1),
                                )
                                loupe = change.position to picked
                                change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                change.consume()
                            }
                            loupe = null
                            picking = false
                            choose(picked)
                        } else {
                            val points = mutableListOf(start)
                            // El grosor va con el zoom: en pantalla se ve igual y acercarse sirve para el detalle.
                            val thickness = (if (eraser) width * 2 else width) / viewport.zoom
                            val style = if (eraser) Brush.ERASER else brush
                            fun traced() = base.draw(Line(points.toList(), color, thickness, style))
                            var pinching = false
                            var travelled = 0f
                            preview = traced()
                            // Sobre una foto, texto o sticker, dejar el dedo quieto lo agarra; si se mueve, dibuja encima.
                            val hit = base.stickerAt(start.x, start.y)
                            if (hit != null && staysStill(down)) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                preview = null
                                if (manipulate(base, hit, scale) { preview = it }) {
                                    // Soltar sin mover: menú en las fotos, y en los textos se vuelven a escribir.
                                    val sticker = base.layers[hit] as Sticker
                                    if (sticker.isPhoto) selected = hit
                                    else if (sticker.image == null) { editing = hit; dialog = Picker.TEXT }
                                }
                                preview = null
                                return@awaitEachGesture
                            }
                            // La espera pudo terminar con un evento (moverse, levantar, otro dedo) que aún falta atender.
                            var event = if (currentEvent.changes.any { it.id == down.id && it.previousPressed }) currentEvent
                                else awaitPointerEvent()
                            while (true) {
                                if (!pinching && event.changes.count { it.pressed } > 1) {
                                    // Segundo dedo: es un pellizco. Un trazo apenas empezado era el primer dedo llegando.
                                    pinching = true
                                    zooming = true
                                    if (travelled > 24.dp.toPx()) DrawSession.change(traced())
                                    preview = null
                                }
                                if (pinching) {
                                    val centroid = event.calculateCentroid(useCurrent = false)
                                    if (centroid.isSpecified) {
                                        val pan = event.calculatePan()
                                        viewport = viewport.transform(centroid.x, centroid.y, event.calculateZoom(), pan.x, pan.y, side)
                                    }
                                } else {
                                    // Al levantar también cuenta: con la pantalla atrasada, ahí llega lo último del trazo.
                                    event.changes.firstOrNull {
                                        it.id == down.id && (it.pressed || it.previousPressed && it.position != it.previousPosition)
                                    }?.let {
                                        travelled += (it.position - it.previousPosition).getDistance()
                                        points += viewport.toCanvas(it.position.x, it.position.y, side)
                                        preview = traced()
                                    }
                                }
                                event.changes.forEach { it.consume() }
                                if (event.changes.none { it.pressed }) break
                                event = awaitPointerEvent()
                            }
                            zooming = false
                            if (!pinching) DrawSession.change(traced())
                        }
                        preview = null
                    }
                },
            ) {
                drawIntoCanvas {
                    val canvas = it.nativeCanvas
                    canvas.save()
                    canvas.scale(viewport.scale(size.width), viewport.scale(size.width))
                    canvas.translate(-viewport.x, -viewport.y)
                    shown.render(canvas) { layer, index, lines ->
                        val done = (drawing.layers.getOrNull(index) as? Strokes)?.lines.orEmpty()
                        if (done.isNotEmpty()) {
                            caches.getOrPut(index) { StrokeCache() }.draw(layer, done, viewport, size.width.toInt(), zooming)
                        }
                        // El trazo en curso, que todavía no es parte del dibujo.
                        lines.drop(done.size).forEach { layer.drawStroke(it) }
                    }
                    // Sueltan su imagen las capas que ya no son de trazos.
                    caches.keys.retainAll { drawing.layers.getOrNull(it) is Strokes }
                    canvas.restore()
                }
                loupe?.let { (finger, picked) ->
                    // Encima del dedo, para que se vea; junto al borde de arriba, debajo.
                    val radius = 30.dp.toPx()
                    val lift = radius * 2.5f
                    val at = Offset(finger.x, if (finger.y > lift + radius) finger.y - lift else finger.y + lift)
                    drawCircle(Color(picked), radius, at)
                    drawCircle(Color.Black, radius, at, style = Stroke(5.dp.toPx()))
                    drawCircle(Color.White, radius, at, style = Stroke(3.dp.toPx()))
                }
            }
            val menu = selected?.let { index -> (drawing.layers.getOrNull(index) as? Sticker)?.takeIf { it.isPhoto }?.let { index to it } }
            if (menu != null) Box(Modifier.matchParentSize().layout { measurable, constraints ->
                val row = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                val photo = menu.second
                val scale = viewport.scale(constraints.maxWidth.toFloat())
                val (width, height) = photo.imageSize(photo.image!!)
                // Medio alto de la foto ya girada.
                val rad = Math.toRadians(photo.angle.toDouble())
                val half = (abs(sin(rad)) * width + abs(cos(rad)) * height).toFloat() / 2 * scale
                val x = (photo.x - viewport.x) * scale - row.width / 2
                val y = (photo.y - viewport.y) * scale
                val gap = 8.dp.toPx()
                // Encima de la foto; si no cabe, debajo; y si tampoco, pegado arriba.
                var top = y - half - gap - row.height
                if (top < 0) top = y + half + gap
                if (top + row.height > constraints.maxHeight) top = 0f
                layout(constraints.maxWidth, constraints.maxHeight) {
                    row.place(x.roundToInt().coerceIn(0, maxOf(constraints.maxWidth - row.width, 0)), top.roundToInt())
                }
            }) {
                PhotoMenu { action ->
                    val (index, photo) = menu
                    selected = null
                    when (action) {
                        PhotoAction.CROP -> cropping = index
                        PhotoAction.FLIP -> DrawSession.change(drawing.withLayer(index, photo.copy(flipped = !photo.flipped)))
                        PhotoAction.DUPLICATE -> addSticker(
                            photo.copy(x = (photo.x + 60f).coerceAtMost(drawing.width), y = (photo.y + 60f).coerceAtMost(drawing.height)),
                        )
                        PhotoAction.FRONT -> DrawSession.change(drawing.toFront(index))
                        PhotoAction.DELETE -> DrawSession.change(drawing.withLayer(index, null))
                    }
                }
            }
            if (viewport.zoom > 1f) FilledTonalButton(
                onClick = { viewport = fitted },
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
            ) { Text("100 %") }
        } }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // El primer toque vuelve al lápiz; el segundo abre la lista.
            FilterChip(
                !eraser, { if (eraser) eraser = false else showBrushes = !showBrushes }, { Text("${brush.label} ▾") },
                leadingIcon = { ToolIcon(R.drawable.ic_draw) },
            )
            FilterChip(eraser, { eraser = true; showBrushes = false }, { Text("Borrador") }, leadingIcon = { ToolIcon(R.drawable.ic_eraser) })
            Tool(R.drawable.ic_layers, "Capas") { selected = null; dialog = Picker.LAYERS }
            Tool(R.drawable.ic_text, "Texto") { editing = null; dialog = Picker.TEXT }
            Tool(R.drawable.ic_sticker, "Sticker") { dialog = Picker.STICKER }
            if (!asPhoto) Tool(R.drawable.ic_background, "Fondo") { dialog = Picker.BACKGROUND }
            Tool(R.drawable.ic_gallery, "Foto") { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        }
        if (showBrushes) BrushRow(brush, color) { brush = it; eraser = false; showBrushes = false }
        ColorBar(
            color, recent, picking,
            onPalette = { picking = false; dialog = Picker.COLOR },
            onDropper = { picking = !picking },
        ) { color = it; eraser = false; picking = false }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Grosor", style = MaterialTheme.typography.bodySmall)
            Slider(width, { width = it }, Modifier.weight(1f), valueRange = 4f..80f)
        }
        if (error.isNotEmpty()) Text(error, style = MaterialTheme.typography.bodySmall)
        else if (picking) Text("Toca el lienzo o arrastra el dedo para tomar un color.", style = MaterialTheme.typography.bodySmall)
        else if (drawing.layers.any { it is Sticker }) Text(
            "Mantén pulsado para mover una foto, texto o sticker. Sin soltar, con dos dedos se agranda y gira; " +
                "fuera del lienzo se borra. Un texto se cambia manteniéndolo y soltando.",
            style = MaterialTheme.typography.bodySmall,
        )
    }

    cropping?.let { index ->
        val photo = drawing.layers.getOrNull(index) as? Sticker
        val image = photo?.image
        if (photo != null && image != null) CropDialog(image, photo.crop, photo.flipped, onCancel = { cropping = null }) { crop ->
            val at = recrop(Placement(photo.x, photo.y, photo.size), photo.angle, photo.flipped, image.width, image.height, photo.crop, crop)
            DrawSession.change(drawing.withLayer(index, photo.copy(crop = crop, x = at.x, y = at.y, size = at.size)))
            cropping = null
        }
    }
    when (dialog) {
        Picker.TEXT -> {
            val old = editing?.let { drawing.layers.getOrNull(it) as? Sticker }
            TextDialog(
                old ?: lastText.copy(color = color or OPAQUE),
                colors = (listOf((old?.color ?: color) or OPAQUE) + recent.map { it or OPAQUE } + PALETTE).distinct(),
                onDismiss = { dialog = null },
            ) { written ->
                recent = addRecent(recent, written.color)
                store.recentColors = recent
                lastText = written.copy(text = "", x = 0f, y = 0f, size = 110f, angle = 0f)
                val index = editing
                if (old != null && index != null) {
                    DrawSession.change(drawing.withLayer(index, written))
                    dialog = null
                } else {
                    // Si no cabe a lo ancho, entra más pequeño.
                    val fits = minOf(1f, drawing.width * 0.9f / textBox(written).first)
                    addSticker(written.copy(x = viewport.center.x, y = viewport.center.y, size = written.size * fits))
                }
            }
        }
        Picker.STICKER -> AlertDialog(
            onDismissRequest = { dialog = null },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    STICKERS.chunked(4).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            row.forEach { id ->
                                Image(painterResource(id), null, Modifier.size(58.dp).clickable {
                                    addSticker(Sticker("", viewport.center.x, viewport.center.y, 280f, image = rasterize(ctx, id)))
                                })
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text("Cancelar") } },
        )
        Picker.COLOR -> ColorSheet(color, translucent = true, onDismiss = { dialog = null }) { choose(it); dialog = null }
        Picker.BACKGROUND -> ColorSheet(drawing.background, translucent = false, onDismiss = { dialog = null }) {
            DrawSession.change(DrawSession.drawing.copy(background = it, photo = null))
            dialog = null
        }
        Picker.LAYERS -> LayersSheet(drawing, onDismiss = { dialog = null }) { DrawSession.change(it) }
        null -> {}
    }
    if (discard) AlertDialog(
        onDismissRequest = { discard = false },
        title = { Text("¿Salir sin enviar?") },
        text = { Text(if (DrawSession.edited) "Queda guardado en Borradores para seguir después." else "Se perderá lo que no hayas enviado.") },
        confirmButton = {
            Row {
                if (DrawSession.edited) TextButton(onClick = {
                    discard = false
                    scope.launch {
                        withContext(Dispatchers.IO) { runCatching { DrawSession.autosave(ctx) } }
                        DrawSession.clear(); onClose()
                    }
                }) { Text("Guardar y salir") }
                TextButton(onClick = {
                    discard = false
                    Drafts.delete(ctx, DrawSession.draftId); DrawSession.clear(); onClose()
                }) { Text("Descartar") }
            }
        },
        dismissButton = { TextButton(onClick = { discard = false }) { Text("Seguir") } },
    )
}

/** Lado largo con el que se carga una foto para retocarla. */
private const val PHOTO_SIZE = 2160

fun loadPhoto(ctx: Context, uri: Uri): Bitmap = LocalFiles.decodeScaled(ctx, uri, PHOTO_SIZE)

fun loadPhoto(bytes: ByteArray): Bitmap = LocalFiles.decodeScaled(bytes, PHOTO_SIZE)

/** true si el dedo se queda en su sitio, él solo, lo que dura un toque largo. */
private suspend fun AwaitPointerEventScope.staysStill(down: PointerInputChange): Boolean =
    withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
        do {
            val changes = awaitPointerEvent().changes
            changes.forEach { it.consume() }
            val finger = changes.firstOrNull { it.id == down.id }
        } while (
            finger != null && finger.pressed && changes.count { it.pressed } == 1 &&
            (finger.position - down.position).getDistance() <= viewConfiguration.touchSlop
        )
    } == null

/**
 * Mueve con un dedo, y agranda y gira con dos, el sticker de la capa [index] de [base] hasta que se levantan.
 * Si acaba fuera del lienzo se borra. [scale] son los píxeles de pantalla por unidad del lienzo.
 * Devuelve true si se soltó sin haberlo movido.
 */
private suspend fun AwaitPointerEventScope.manipulate(base: Drawing, index: Int, scale: Float, onPreview: (Drawing) -> Unit): Boolean {
    var sticker = base.layers[index] as Sticker
    var turn = sticker.angle // sin el imán, para que se pueda salir de la posición recta
    val sizes = if (sticker.image == null) 50f..700f else 100f..1600f
    // El temblor del dedo no mueve nada: soltar en su sitio abre el menú de las fotos.
    var moved = false
    var held = Offset.Zero
    do {
        val event = awaitPointerEvent()
        var pan = event.calculatePan()
        if (!moved) {
            held += pan
            if (event.changes.count { it.pressed } < 2 && held.getDistance() <= viewConfiguration.touchSlop) {
                event.changes.forEach { it.consume() }
                continue
            }
            moved = true
            pan = held
        }
        val rotation = event.calculateRotation()
        turn += rotation
        sticker = sticker.copy(
            angle = if (rotation == 0f) sticker.angle else snapAngle(turn) % 360f,
            x = sticker.x + pan.x / scale, y = sticker.y + pan.y / scale,
            size = (sticker.size * event.calculateZoom()).coerceIn(sizes),
        )
        onPreview(base.withLayer(index, sticker))
        event.changes.forEach { it.consume() }
    } while (event.changes.any { it.pressed })
    if (!moved) return true
    val outside = sticker.x !in 0f..base.width || sticker.y !in 0f..base.height
    DrawSession.change(base.withLayer(index, sticker.takeUnless { outside }))
    return false
}

private fun rasterize(ctx: Context, @DrawableRes id: Int): Bitmap = ContextCompat.getDrawable(ctx, id)!!.toBitmap(720, 720)

@Composable
private fun ToolIcon(@DrawableRes icon: Int) = Icon(painterResource(icon), null, Modifier.size(18.dp))

@Composable
private fun Tool(@DrawableRes icon: Int, label: String, onClick: () -> Unit) =
    AssistChip(onClick, { Text(label) }, leadingIcon = { ToolIcon(icon) })

/** Una muestra de cada lápiz, pintada con el mismo código que el dibujo. */
@Composable
private fun BrushRow(selected: Brush, color: Int, onPick: (Brush) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Brush.entries.filter { it != Brush.ERASER }.forEach { brush ->
            Surface(
                onClick = { onPick(brush) },
                shape = MaterialTheme.shapes.medium,
                color = Color.White, contentColor = Color.DarkGray,
                border = BorderStroke(2.dp, if (brush == selected) MaterialTheme.colorScheme.primary else Color.LightGray),
            ) {
                Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Canvas(Modifier.size(72.dp, 36.dp)) {
                        val points = (0..40).map {
                            val t = it / 40f
                            Point(size.width * (0.1f + 0.8f * t), size.height * (0.5f - 0.22f * kotlin.math.sin(t * 6.2832f)))
                        }
                        drawIntoCanvas { it.nativeCanvas.drawStroke(Line(points, color, 4.dp.toPx(), brush)) }
                    }
                    Text(brush.label, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

private const val OPAQUE = 0xFF000000.toInt()

/** El lienzo pintado a [scale] píxeles por unidad. */
internal fun Drawing.toBitmap(scale: Float = 1f): Bitmap =
    Bitmap.createBitmap((width * scale).roundToInt(), (height * scale).roundToInt(), Bitmap.Config.ARGB_8888).also {
        val canvas = android.graphics.Canvas(it)
        canvas.scale(scale, scale)
        render(canvas)
    }

/** Una foto retocada sale con su forma y, si da, con más resolución que un dibujo (hasta 2160 px de lado largo). */
private fun Drawing.toPhoto(): ByteArray {
    val long = photo?.let { maxOf(it.width, it.height) } ?: 0
    return LocalFiles.jpeg(toBitmap(long.coerceIn(CANVAS_SIZE.toInt(), PHOTO_SIZE) / CANVAS_SIZE), 92)
}

/** Exporta el lienzo, lo guarda en Imágenes/Naranjita Notas y lo deja en el outbox. */
private fun enqueueDrawing(ctx: Context, drawing: Drawing) {
    val bitmap = drawing.toBitmap()
    val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }.toByteArray()
    val ts = System.currentTimeMillis()
    LocalFiles.saveDrawing(ctx, bytes, "naranjita_enviada_$ts.jpg")
    LocalFiles.saveSentThumb(ctx, bytes)
    val id = UUID.randomUUID().toString()
    val out = File(LocalFiles.outbox(ctx), "$id.draw").apply { writeBytes(bytes) }
    Scheduler.send(ctx, id, out.path, at = ts)
}

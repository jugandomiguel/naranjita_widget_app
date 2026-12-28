package com.miguel.parejawidget.ui

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.media.MediaMetadataRetriever
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.data.GalleryPhoto
import com.miguel.parejawidget.data.publishedTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_SIDE = 2160
private const val MAX_ZOOM = 5f

/** Foto, dibujo o video a pantalla completa, sin salir de la app. Se abre en [start] y se desliza por [items]. */
@Composable
fun MediaViewer(
    items: List<GalleryPhoto>, start: GalleryPhoto, onClose: () -> Unit, onDraw: (GalleryPhoto) -> Unit,
    /** Sin esto no se ofrece borrar. */
    onDelete: ((GalleryPhoto) -> Unit)? = null,
) {
    val ctx = LocalContext.current
    if (items.isEmpty()) return
    var deleting by remember { mutableStateOf<GalleryPhoto?>(null) }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // Dentro del diálogo: fuera, el número de páginas cambia antes que la lista y falla si llega una foto con el visor abierto.
        val pager = rememberPagerState(items.indexOfFirst { it.uri == start.uri }.coerceAtLeast(0)) { items.size }
        var zoomed by remember { mutableStateOf(false) }
        LaunchedEffect(pager.settledPage) { zoomed = false }
        val p = items[pager.currentPage.coerceIn(items.indices)]
        Column(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClose, Modifier.semantics { contentDescription = "Cerrar" }) {
                    Text("✕", color = Color.White)
                }
                Column(Modifier.weight(1f)) {
                    val what = if (p.video) "video" else if (p.drawing) "dibujo" else "foto"
                    val title = remember(p) {
                        if (p.sent) "Tu $what"
                        else "${what.replaceFirstChar { it.uppercase() }} de " +
                            if (p.former) "una pareja anterior" else Store(ctx).partnerDisplay.ifBlank { "tu pareja" }
                    }
                    val time = publishedTime(p.ts)
                    Text(title, color = Color.White)
                    Text(
                        "${if (p.video || p.drawing) "Publicado" else "Publicada"} ${if (time.startsWith("1:")) "a la" else "a las"} $time",
                        color = Color.White.copy(alpha = 0.7f),
                    )
                }
            }
            HorizontalPager(
                pager, Modifier.fillMaxWidth().weight(1f).clipToBounds(), userScrollEnabled = !zoomed,
                pageSpacing = 16.dp, key = { items[it].uri.toString() },
            ) { page ->
                val item = items[page]
                val settled = page == pager.settledPage
                Box(Modifier.fillMaxSize().clipToBounds(), Alignment.Center) {
                    // Solo tiene reproductor el video en el que se quedó; los de al lado enseñan su primer cuadro.
                    if (!item.video) ImageContent(item.uri, settled) { zoomed = it }
                    else VideoPage(item.uri, settled)
                }
            }
            Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton(onClick = { openMedia(ctx, p) }) { Text("Ver en la galería") }
                if (!p.video) TextButton(onClick = { onDraw(p) }) { Text("Dibujar encima") }
                if (onDelete != null) TextButton(onClick = { deleting = p }) { Text("Borrar") }
            }
        }
        deleting?.let { d ->
            AlertDialog(
                onDismissRequest = { deleting = null },
                title = { Text(if (d.video) "¿Borrar este video?" else if (d.drawing) "¿Borrar este dibujo?" else "¿Borrar esta foto?") },
                text = { Text("Se borra de Naranjita y de la galería de este teléfono. No cambia nada en el de tu pareja.") },
                confirmButton = { TextButton(onClick = { deleting = null; onDelete?.invoke(d) }) { Text("Borrar") } },
                dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancelar") } },
            )
        }
    }
}

@Composable
private fun Failed() = Text("No se pudo abrir", color = Color.White)

@Composable
private fun ImageContent(uri: Uri, settled: Boolean, onZoomed: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    val image by produceState<Bitmap?>(null) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ ->
                    val side = maxOf(info.size.width, info.size.height)
                    if (side > MAX_SIDE) d.setTargetSize(info.size.width * MAX_SIDE / side, info.size.height * MAX_SIDE / side)
                }
            }.getOrNull()
        }
        failed = value == null
    }
    if (failed) Failed()
    val bmp = image ?: return
    var size by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    // Ampliada, el dedo mueve la foto; sin ampliar, pasa a la siguiente.
    val zoomedIn = zoom > 1f
    LaunchedEffect(settled, zoomedIn) { if (settled) onZoomed(zoomedIn) else { zoom = 1f; offset = Offset.Zero } }
    fun clamp(o: Offset, z: Float): Offset {
        val x = size.width * (z - 1) / 2; val y = size.height * (z - 1) / 2
        return Offset(o.x.coerceIn(-x, x), o.y.coerceIn(-y, y))
    }
    Image(
        bmp.asImageBitmap(), null,
        Modifier.fillMaxSize().onSizeChanged { size = it }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { at ->
                    if (zoom > 1f) { zoom = 1f; offset = Offset.Zero }
                    else {
                        zoom = 2.5f
                        offset = clamp((Offset(size.width / 2f, size.height / 2f) - at) * (zoom - 1), zoom)
                    }
                })
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val e = awaitPointerEvent()
                        val z = (zoom * e.calculateZoom()).coerceIn(1f, MAX_ZOOM)
                        val pan = e.calculatePan()
                        if (z != zoom || (z > 1f && pan != Offset.Zero)) {
                            offset = clamp(offset * (z / zoom) + pan, z)
                            zoom = z
                        }
                        if (zoom > 1f || e.changes.size > 1) e.changes.forEach { if (it.positionChanged()) it.consume() }
                    } while (e.changes.any { it.pressed })
                }
            }
            .graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = offset.x; translationY = offset.y },
        contentScale = ContentScale.Fit,
    )
}

/**
 * La portada se queda puesta hasta que el reproductor pinta su primer cuadro: antes de eso es negro. Se carga una
 * vez por página, así que ya está lista al soltar el dedo.
 */
@Composable
private fun VideoPage(uri: Uri, settled: Boolean) {
    val ctx = LocalContext.current
    val cover by produceState<Bitmap?>(null) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                // El primer cuadro: la miniatura de MediaStore puede ser de cualquier momento.
                MediaMetadataRetriever().use {
                    it.setDataSource(ctx, uri)
                    it.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 1080, 1920)
                }
            }.getOrNull()
        }
    }
    var rendered by remember { mutableStateOf(false) }
    if (settled) VideoContent(uri) { rendered = it } else SideEffect { rendered = false }
    if (!settled || !rendered) {
        cover?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
    }
    if (!settled) PlayBadge(72.dp)
}

@Composable
private fun VideoContent(uri: Uri, onRendered: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    val player = remember {
        ExoPlayer.Builder(ctx).build().apply {
            addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) { failed = true; onRendered(true) }
                override fun onRenderedFirstFrame() {
                    onRendered(true)
                }
            })
            setMediaItem(MediaItem.fromUri(uri))
            // Queda en el primer cuadro: reproducir lo decide quien mira.
            prepare()
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { player.pause() }
    if (failed) Failed()
    else AndroidView(
        factory = { PlayerView(it).apply {
                this.player = player; keepScreenOn = true
                setShowPreviousButton(false); setShowNextButton(false)
            } },
        modifier = Modifier.fillMaxSize(),
        onRelease = { it.player = null },
    )
}

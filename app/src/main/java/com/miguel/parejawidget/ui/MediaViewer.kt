package com.miguel.parejawidget.ui

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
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

/** Foto, dibujo o video a pantalla completa, sin salir de la app. */
@Composable
fun MediaViewer(p: GalleryPhoto, onClose: () -> Unit, onDraw: () -> Unit) {
    val ctx = LocalContext.current
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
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
            Box(Modifier.fillMaxWidth().weight(1f).clipToBounds(), Alignment.Center) {
                key(p.uri) { if (p.video) VideoContent(p.uri) else ImageContent(p.uri) }
            }
            Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton(onClick = { openMedia(ctx, p) }) { Text("Ver en la galería") }
                if (!p.video) TextButton(onClick = onDraw) { Text("Dibujar encima") }
            }
        }
    }
}

@Composable
private fun Failed() = Text("No se pudo abrir", color = Color.White)

@Composable
private fun ImageContent(uri: Uri) {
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
                    } while (e.changes.any { it.pressed })
                }
            }
            .graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = offset.x; translationY = offset.y },
        contentScale = ContentScale.Fit,
    )
}

@Composable
private fun VideoContent(uri: Uri) {
    val ctx = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    val player = remember {
        ExoPlayer.Builder(ctx).build().apply {
            addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) { failed = true }
            })
            setMediaItem(MediaItem.fromUri(uri))
            prepare()
            playWhenReady = true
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

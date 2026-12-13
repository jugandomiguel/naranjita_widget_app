package com.miguel.parejawidget.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.data.*
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class Sender(val photo: () -> Unit, val video: () -> Unit, val gallery: () -> Unit)

/** Cámara, grabadora y selector. Viven fuera de las pestañas porque el menú los abre desde cualquiera. */
@Composable
fun rememberSender(
    store: Store, onStatus: (String) -> Unit,
    onImage: (bytes: ByteArray, fromCamera: Boolean) -> Unit, // las imágenes pasan por el editor antes de enviarse
): Sender {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val shot = remember { File(ctx.cacheDir, "shots").apply { mkdirs() }.let { File(it, "shot.jpg") } }
    val uri = remember { FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", shot) }

    val videoShot = remember { File(shot.parentFile, "video.mp4") }
    val videoUri = remember { FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", videoShot) }
    fun sendVideo(source: () -> InputStream, fromCamera: Boolean) {
        scope.launch {
            onStatus("Preparando el video…")
            runCatching { withContext(Dispatchers.IO) { enqueueVideo(ctx, store, source, fromCamera) } }
                .onSuccess { long ->
                    onStatus(if (long) "El video dura más de ${Videos.MAX_SECONDS} s: se envía solo el principio" else "")
                    store.lastSentTs = System.currentTimeMillis()
                }
                .onFailure { onStatus("No se pudo leer ese video") }
            if (fromCamera) videoShot.delete()
        }
    }
    val recorder = rememberLauncherForActivityResult(remember { ShortVideo() }) { ok ->
        if (ok) sendVideo({ videoShot.inputStream() }, fromCamera = true)
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (!ok) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = withContext(Dispatchers.IO) { runCatching { shot.readBytes().also { shot.delete() } } }
            bytes.onSuccess { onImage(it, true) }.onFailure { onStatus("No se pudo leer la foto") }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked ->
        if (picked == null) return@rememberLauncherForActivityResult
        if (ctx.contentResolver.getType(picked)?.startsWith("video/") == true) {
            sendVideo({ checkNotNull(ctx.contentResolver.openInputStream(picked)) }, fromCamera = false)
        } else scope.launch {
            runCatching { withContext(Dispatchers.IO) { LocalFiles.readAsJpeg(ctx, picked) } }
                .onSuccess { onStatus(""); onImage(it, false) }
                .onFailure { onStatus("No se pudo leer esa imagen") }
        }
    }
    return Sender(
        photo = { camera.launch(uri) },
        video = { recorder.launch(videoUri) },
        gallery = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
    )
}

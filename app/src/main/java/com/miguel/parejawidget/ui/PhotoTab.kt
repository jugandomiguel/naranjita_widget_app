package com.miguel.parejawidget.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.miguel.parejawidget.BuildConfig
import com.miguel.parejawidget.MainActivity
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.data.*
import com.miguel.parejawidget.update.RemoteVersion
import com.miguel.parejawidget.update.Updater
import com.miguel.parejawidget.work.Scheduler
import com.miguel.parejawidget.work.SendWorker
import java.io.InputStream
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PhotoTab(store: Store, shootOnStart: Boolean) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var partner by remember { mutableStateOf<Bitmap?>(LocalFiles.partnerThumb(ctx)) }
    var partnerTs by remember { mutableLongStateOf(LocalFiles.partnerTs(ctx)) }
    var status by remember { mutableStateOf("") }
    var update by remember { mutableStateOf<RemoteVersion?>(null) }
    val shot = remember { File(ctx.cacheDir, "shots").apply { mkdirs() }.let { File(it, "shot.jpg") } }
    val uri = remember { FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", shot) }

    val videoShot = remember { File(shot.parentFile, "video.mp4") }
    val videoUri = remember { FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", videoShot) }
    var partnerVideo by remember { mutableStateOf(LocalFiles.partnerIsVideo(ctx)) }
    fun refreshPartner() {
        partner = LocalFiles.partnerThumb(ctx); partnerTs = LocalFiles.partnerTs(ctx); partnerVideo = LocalFiles.partnerIsVideo(ctx)
    }
    fun sendVideo(source: () -> InputStream, fromCamera: Boolean) {
        scope.launch {
            status = "Preparando el video…"
            runCatching { withContext(Dispatchers.IO) { enqueueVideo(ctx, store, source, fromCamera) } }
                .onSuccess { long ->
                    status = if (long) "El video dura más de ${Videos.MAX_SECONDS} s: se envía solo el principio" else ""
                    store.lastSentTs = System.currentTimeMillis()
                }
                .onFailure { status = "No se pudo leer ese video" }
            if (fromCamera) videoShot.delete()
        }
    }
    val recorder = rememberLauncherForActivityResult(remember { ShortVideo() }) { ok ->
        if (ok) sendVideo({ videoShot.inputStream() }, fromCamera = true)
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (!ok) return@rememberLauncherForActivityResult
        scope.launch {
            withContext(Dispatchers.IO) { enqueuePhoto(ctx, shot.readBytes()); shot.delete() }
            store.lastSentTs = System.currentTimeMillis()
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked ->
        if (picked == null) return@rememberLauncherForActivityResult
        if (ctx.contentResolver.getType(picked)?.startsWith("video/") == true) {
            sendVideo({ checkNotNull(ctx.contentResolver.openInputStream(picked)) }, fromCamera = false)
        } else scope.launch {
            runCatching { withContext(Dispatchers.IO) { enqueuePhoto(ctx, LocalFiles.readAsJpeg(ctx, picked)) } }
                .onSuccess { status = ""; store.lastSentTs = System.currentTimeMillis() }
                .onFailure { status = "No se pudo leer esa imagen" }
        }
    }
    // Una sola vez: al volver a la pestaña deslizando no se abre de nuevo.
    var shotOpened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (shootOnStart && !shotOpened) { shotOpened = true; camera.launch(uri) } }

    // Mientras la app está abierta, escucha fichas nuevas en vivo.
    DisposableEffect(Unit) {
        var reg: com.google.firebase.firestore.ListenerRegistration? = null
        scope.launch {
            runCatching { Cloud.ensureAuth() }
            reg = Cloud.listenPhotos(ctx) { docs ->
                scope.launch(Dispatchers.IO) {
                    runCatching { Cloud.processPhotos(ctx, docs) { refreshPartner() } }
                    refreshPartner()
                }
            }
        }
        onDispose { reg?.remove() }
    }
    LaunchedEffect(Unit) {
        runCatching { Updater.checkForUpdate(BuildConfig.VERSION_CODE) }.onSuccess { update = it }
    }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(Modifier.fillMaxWidth().weight(1f)) {
            val b = partner
            if (b == null) Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Aquí aparecerá la foto de tu pareja 💌") }
            else Box(Modifier.fillMaxSize().clickable(enabled = partnerVideo) {
                scope.launch {
                    // La miniatura llega antes que el video completo.
                    val saved = withContext(Dispatchers.IO) {
                        LocalFiles.gallery(ctx).firstOrNull { it.video && !it.sent && it.ts == partnerTs }
                    }
                    if (saved != null) { status = ""; openMedia(ctx, saved) }
                    else status = "El video todavía se está descargando"
                }
            }) {
                Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                if (partnerVideo) PlayBadge(72.dp, Modifier.align(Alignment.Center))
                Text(ago(partnerTs), Modifier.align(Alignment.BottomStart).background(androidx.compose.ui.graphics.Color(0x99000000)).padding(8.dp),
                    color = androidx.compose.ui.graphics.Color.White)
            }
        }
        val incoming by Cloud.incoming.collectAsState()
        incoming?.let {
            ProgressLine("Recibiendo ${if (it.video) "video" else "foto"}…", it.done * 100 / maxOf(it.total, 1))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { camera.launch(uri) }, Modifier.weight(1f)) { Text("📷 Foto") }
            Button(onClick = { recorder.launch(videoUri) }, Modifier.weight(1f)) { Text("🎥 Video") }
        }
        OutlinedButton(
            onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
            Modifier.fillMaxWidth(),
        ) { Text("🖼️ Enviar desde la galería") }
        SendStatus(store)
        if (status.startsWith("Preparando")) ProgressLine(status, -1)
        else if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodySmall)
        val installStatus by Updater.installStatus.collectAsState()
        if (installStatus.isNotEmpty()) Text(installStatus, style = MaterialTheme.typography.bodySmall)
        val updating by Updater.busy.collectAsState()
        val downloaded by Updater.downloadPercent.collectAsState()
        update?.let { v ->
            // Se vuelve a leer al regresar de Ajustes; si no, el botón se queda en "Permitir".
            var canInstall by remember { mutableStateOf(ctx.packageManager.canRequestPackageInstalls()) }
            LifecycleResumeEffect(Unit) {
                canInstall = ctx.packageManager.canRequestPackageInstalls()
                onPauseOrDispose { }
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("Nueva versión ${v.versionName}", style = MaterialTheme.typography.titleSmall)
                    if (v.notes.isNotBlank()) Text(v.notes, style = MaterialTheme.typography.bodySmall)
                    downloaded?.let { ProgressLine("Descargando actualización…", it) }
                    Button(enabled = !updating, onClick = {
                        if (!canInstall) (ctx as? MainActivity)?.openInstallPermission()
                        else scope.launch { Updater.downloadAndInstall(ctx, v) }
                    }) { Text(if (canInstall) "Actualizar" else "Permitir instalar y actualizar") }
                }
            }
        }
    }
}

/** Texto con barra debajo; [percent] negativo = barra sin porcentaje. */
@Composable
fun ProgressLine(label: String, percent: Int) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(if (percent < 0) label else "$label $percent %", style = MaterialTheme.typography.bodySmall)
        if (percent < 0) LinearProgressIndicator(Modifier.fillMaxWidth())
        else LinearProgressIndicator({ percent / 100f }, Modifier.fillMaxWidth())
    }
}

/** Guarda la foto en la galería del teléfono y la deja en el outbox para subirla. */
private fun enqueuePhoto(ctx: Context, bytes: ByteArray) {
    runCatching { LocalFiles.saveToGallery(ctx, bytes, "naranjita_enviada_${System.currentTimeMillis()}.jpg") }
    LocalFiles.saveSentThumb(ctx, bytes)
    val id = UUID.randomUUID().toString()
    val out = File(LocalFiles.outbox(ctx), "$id.jpg").apply { writeBytes(bytes) }
    Scheduler.send(ctx, id, out.path)
}

/** La cámara del teléfono con límite de duración (algunas lo ignoran: igual se recorta al comprimir). */
private class ShortVideo : ActivityResultContracts.CaptureVideo() {
    override fun createIntent(context: Context, input: Uri): Intent =
        super.createIntent(context, input).putExtra(MediaStore.EXTRA_DURATION_LIMIT, Videos.MAX_SECONDS)
            .putExtra(MediaStore.EXTRA_VIDEO_QUALITY, 1)
}

/**
 * Copia el video al outbox (se comprime y sube en segundo plano). Si se grabó aquí y así está configurado,
 * guarda el original; si no, la galería recibe la copia comprimida. Devuelve true si habrá recorte.
 */
private fun enqueueVideo(ctx: Context, store: Store, source: () -> InputStream, fromCamera: Boolean): Boolean {
    val id = UUID.randomUUID().toString()
    val ts = System.currentTimeMillis()
    val file = File(LocalFiles.outbox(ctx), "$id.video")
    val poster: ByteArray
    try {
        source().use { i -> file.outputStream().use { i.copyTo(it) } }
        poster = Videos.poster(file)
    } catch (e: Exception) {
        file.delete()
        throw e
    }
    val keptOriginal = fromCamera && store.keepOriginalVideo &&
        runCatching { LocalFiles.saveToGallery(ctx, file, "naranjita_enviada_$ts.mp4", true) }.isSuccess
    if (!keptOriginal) store.setCopyTs(id, ts)
    LocalFiles.saveSentThumb(ctx, poster)
    val long = Videos.durationMs(file) > Videos.MAX_SECONDS * 1000 + 500
    Scheduler.send(ctx, id, file.path)
    return long
}

/** Qué pasó con la última foto propia: subiendo, pendiente, fallida o enviada. */
@Composable
private fun SendStatus(store: Store) {
    val ctx = LocalContext.current
    val works by remember { WorkManager.getInstance(ctx).getWorkInfosByTagFlow(Scheduler.SEND_TAG) }
        .collectAsState(initial = emptyList())
    val pending = remember(works) {
        LocalFiles.outbox(ctx).listFiles().orEmpty().filter { it.extension != "tmp" }.distinctBy { it.nameWithoutExtension }
    }
    val thumb = remember(works) { LocalFiles.sentThumb(ctx) }
    val active = works.filter { it.state == WorkInfo.State.RUNNING }
    val running = active.isNotEmpty()
    val queued = works.any { it.state == WorkInfo.State.ENQUEUED }
    val text = when {
        pending.isEmpty() && store.lastDeliveredTs > 0 -> "Enviada ✓ ${ago(store.lastDeliveredTs)}"
        pending.isEmpty() -> return
        running -> null // lo cuentan las barras
        queued -> "Pendiente: se reintenta sola cuando haya conexión"
        else -> "No se pudo enviar"
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        thumb?.let {
            Image(it.asImageBitmap(), "Tu última foto", Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (text != null) Text(text, style = MaterialTheme.typography.bodySmall)
            else active.forEach {
                val percent = it.progress.getInt(SendWorker.PROGRESS_PERCENT, -1)
                val label = when {
                    percent < 0 -> "Preparando…"
                    it.progress.getBoolean(SendWorker.PROGRESS_COMPRESSING, false) -> "Comprimiendo video…"
                    else -> "Subiendo…"
                }
                ProgressLine(label, percent)
            }
        }
        if (pending.isNotEmpty() && !running) TextButton(onClick = {
            pending.forEach { Scheduler.send(ctx, it.nameWithoutExtension, it.path, ExistingWorkPolicy.REPLACE) }
        }) { Text("Reintentar") }
    }
}

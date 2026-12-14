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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.work.NetworkType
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PhotoTab(store: Store, status: String, onStatus: (String) -> Unit, mediaVersion: Int) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var latest by remember { mutableStateOf(LocalFiles.latest(ctx, Show.ALL)) }
    var update by remember { mutableStateOf<RemoteVersion?>(null) }
    LaunchedEffect(mediaVersion) { latest = LocalFiles.latest(ctx, Show.ALL) }
    LaunchedEffect(Unit) {
        runCatching { Updater.checkForUpdate(BuildConfig.VERSION_CODE) }.onSuccess { update = it }
    }

    Column(Modifier.fillMaxSize().padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = MenuSpace), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
        Card(Modifier.fillMaxSize()) {
            val last = latest
            if (last == null) Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Aquí aparecerá la foto de ${store.partnerDisplay.ifBlank { "tu pareja" }} 💌") }
            else Box(Modifier.fillMaxSize().clickable(enabled = last.video) {
                scope.launch {
                    // La miniatura llega antes que el video completo.
                    val saved = withContext(Dispatchers.IO) {
                        LocalFiles.gallery(ctx).firstOrNull { it.video && !it.sent && it.ts == last.ts }
                    }
                    if (saved != null) { onStatus(""); openMedia(ctx, saved) }
                    else onStatus(if (Kind.VIDEO in Cloud.waiting.value) "El video espera Wi‑Fi" else "El video todavía se está descargando")
                }
            }) {
                // Un dibujo se ve entero; una foto llena la tarjeta.
                Image(last.image.asImageBitmap(), null, Modifier.fillMaxSize(),
                    contentScale = if (last.drawing) ContentScale.Fit else ContentScale.Crop)
                if (last.video) PlayBadge(72.dp, Modifier.align(Alignment.Center))
                Text(ago(last.ts), Modifier.align(Alignment.BottomStart).padding(12.dp).clip(CircleShape)
                    .background(androidx.compose.ui.graphics.Color(0x99000000)).padding(horizontal = 14.dp, vertical = 6.dp),
                    color = androidx.compose.ui.graphics.Color.White)
            }
        }
        SendStatus(store, Modifier.align(Alignment.TopCenter).padding(10.dp))
        }
        val incoming by Cloud.incoming.collectAsState()
        incoming?.let {
            ProgressLine("Recibiendo ${it.kind.label}…", it.done * 100 / maxOf(it.total, 1))
        }
        val waiting by Cloud.waiting.collectAsState()
        if (incoming == null && waiting.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
            val what = when (waiting.singleOrNull()) {
                Kind.PHOTO -> "Una foto"
                Kind.VIDEO -> "Un video"
                Kind.DRAWING -> "Un dibujo"
                null -> "${waiting.size} archivos"
            }
            Text(
                "$what ${if (waiting.size == 1) "espera" else "esperan"} Wi‑Fi",
                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
            )
            TextButton(onClick = { Scheduler.downloadNow(ctx) }) { Text("Descargar ya") }
        }
        if (status.startsWith("Preparando")) ProgressLine(status, -1)
        else if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodySmall)
        val installStatus by Updater.installStatus.collectAsState()
        if (installStatus.isNotEmpty()) Text(installStatus, style = MaterialTheme.typography.bodySmall)
        val updating by Updater.busy.collectAsState()
        val downloaded by Updater.downloadPercent.collectAsState()
        val handedOver by Updater.handedOver.collectAsState()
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
                    val retry = handedOver == v.versionCode
                    if (retry) Text("Si sale Play Protect, acepta analizar la app.", style = MaterialTheme.typography.bodySmall)
                    Button(enabled = !updating, onClick = {
                        if (!canInstall) (ctx as? MainActivity)?.openInstallPermission()
                        else scope.launch { Updater.downloadAndInstall(ctx, v) }
                    }) { Text(when {
                        !canInstall -> "Permitir instalar y actualizar"
                        retry -> "Reintentar instalación"
                        else -> "Actualizar"
                    }) }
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
fun enqueuePhoto(ctx: Context, bytes: ByteArray) {
    runCatching { LocalFiles.saveToGallery(ctx, bytes, "naranjita_enviada_${System.currentTimeMillis()}.jpg") }
    LocalFiles.saveSentThumb(ctx, bytes)
    val id = UUID.randomUUID().toString()
    val out = File(LocalFiles.outbox(ctx), "$id.jpg").apply { writeBytes(bytes) }
    Scheduler.send(ctx, id, out.path)
}

/** La cámara del teléfono con límite de duración (algunas lo ignoran: igual se recorta al comprimir). */
class ShortVideo : ActivityResultContracts.CaptureVideo() {
    override fun createIntent(context: Context, input: Uri): Intent =
        super.createIntent(context, input).putExtra(MediaStore.EXTRA_DURATION_LIMIT, Videos.MAX_SECONDS)
            .putExtra(MediaStore.EXTRA_VIDEO_QUALITY, 1)
}

/**
 * Copia el video al outbox (se comprime y sube en segundo plano). Si se grabó aquí y así está configurado,
 * guarda el original; si no, la galería recibe la copia comprimida. Devuelve true si habrá recorte.
 */
fun enqueueVideo(ctx: Context, store: Store, source: () -> InputStream, fromCamera: Boolean): Boolean {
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

private const val SENT_NOTICE_MS = 5_000L

/** Qué pasa con lo que se está enviando: subiendo, pendiente, fallido o recién enviado. */
@Composable
private fun SendStatus(store: Store, modifier: Modifier) {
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
    // El aviso de «enviada» es pasajero: solo los primeros segundos tras la entrega.
    val delivered = if (pending.isEmpty()) store.lastDeliveredTs else 0L
    var justSent by remember { mutableStateOf(false) }
    LaunchedEffect(delivered) {
        val left = (delivered + SENT_NOTICE_MS - System.currentTimeMillis()).coerceAtMost(SENT_NOTICE_MS)
        justSent = left > 0
        if (justSent) { delay(left); justSent = false }
    }
    // Esperando Wi‑Fi: en cola, con restricción de red sin límite y sin ella ahora mismo.
    val needsWifi = works.any {
        it.state == WorkInfo.State.ENQUEUED && it.constraints.requiredNetworkType == NetworkType.UNMETERED
    } && isMetered(ctx)
    val text = when {
        pending.isEmpty() && justSent -> "Enviada ✓"
        pending.isEmpty() -> return
        running -> null // lo cuentan las barras
        needsWifi -> "Esperando Wi‑Fi"
        queued -> "Pendiente: se reintenta sola cuando haya conexión"
        else -> "No se pudo enviar"
    }
    Surface(
        modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, shadowElevation = 4.dp,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(10.dp)) {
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
                Scheduler.resendPending(ctx, force = needsWifi)
            }) { Text(if (needsWifi) "Enviar ya" else "Reintentar") }
        }
    }
}

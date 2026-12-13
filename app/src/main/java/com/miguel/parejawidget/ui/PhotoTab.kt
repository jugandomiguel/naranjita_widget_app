package com.miguel.parejawidget.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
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

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (!ok) return@rememberLauncherForActivityResult
        scope.launch {
            withContext(Dispatchers.IO) { enqueuePhoto(ctx, shot.readBytes()); shot.delete() }
            store.lastSentTs = System.currentTimeMillis()
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked ->
        if (picked == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { enqueuePhoto(ctx, LocalFiles.readAsJpeg(ctx, picked)) } }
                .onSuccess { status = ""; store.lastSentTs = System.currentTimeMillis() }
                .onFailure { status = "No se pudo leer esa imagen" }
        }
    }
    LaunchedEffect(Unit) { if (shootOnStart) camera.launch(uri) }

    // Mientras la app está abierta, escucha fichas nuevas en vivo.
    DisposableEffect(Unit) {
        var reg: com.google.firebase.firestore.ListenerRegistration? = null
        scope.launch {
            runCatching { Cloud.ensureAuth() }
            reg = Cloud.listenPhotos(ctx) { docs ->
                scope.launch(Dispatchers.IO) {
                    runCatching { Cloud.processPhotos(ctx, docs) }
                    partner = LocalFiles.partnerThumb(ctx); partnerTs = LocalFiles.partnerTs(ctx)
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
            else Box(Modifier.fillMaxSize()) {
                Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Text(ago(partnerTs), Modifier.align(Alignment.BottomStart).background(androidx.compose.ui.graphics.Color(0x99000000)).padding(8.dp),
                    color = androidx.compose.ui.graphics.Color.White)
            }
        }
        Button(onClick = { camera.launch(uri) }, Modifier.fillMaxWidth()) { Text("📷 Tomar y enviar foto") }
        OutlinedButton(
            onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            Modifier.fillMaxWidth(),
        ) { Text("🖼️ Enviar desde la galería") }
        SendStatus(store)
        if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodySmall)
        val installStatus by Updater.installStatus.collectAsState()
        if (installStatus.isNotEmpty()) Text(installStatus, style = MaterialTheme.typography.bodySmall)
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
                    Button(onClick = {
                        if (!canInstall) (ctx as? MainActivity)?.openInstallPermission()
                        else scope.launch {
                            Updater.installStatus.value = ""
                            status = "Descargando actualización…"
                            runCatching { Updater.downloadAndInstall(ctx, v) }
                                .onSuccess { status = "" }
                                .onFailure { status = "Error: ${it.message}" }
                        }
                    }) { Text(if (canInstall) "Actualizar" else "Permitir instalar y actualizar") }
                }
            }
        }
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

/** Qué pasó con la última foto propia: subiendo, pendiente, fallida o enviada. */
@Composable
private fun SendStatus(store: Store) {
    val ctx = LocalContext.current
    val works by remember { WorkManager.getInstance(ctx).getWorkInfosByTagFlow(Scheduler.SEND_TAG) }
        .collectAsState(initial = emptyList())
    val pending = remember(works) { LocalFiles.outbox(ctx).listFiles().orEmpty() }
    val thumb = remember(works) { LocalFiles.sentThumb(ctx) }
    val running = works.any { it.state == WorkInfo.State.RUNNING }
    val queued = works.any { it.state == WorkInfo.State.ENQUEUED }
    val text = when {
        pending.isEmpty() && store.lastDeliveredTs > 0 -> "Enviada ✓ ${ago(store.lastDeliveredTs)}"
        pending.isEmpty() -> return
        running -> "Subiendo…"
        queued -> "Pendiente: se reintenta sola cuando haya conexión"
        else -> "No se pudo enviar"
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        thumb?.let {
            Image(it.asImageBitmap(), "Tu última foto", Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
        }
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        if (pending.isNotEmpty() && !running) TextButton(onClick = {
            pending.forEach { Scheduler.send(ctx, it.nameWithoutExtension, it.path, ExistingWorkPolicy.REPLACE) }
        }) { Text("Reintentar") }
    }
}

package com.miguel.parejawidget.ui

import android.content.Intent
import android.graphics.Bitmap
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@Composable
fun HomeScreen(store: Store, shootOnStart: Boolean, onUnpaired: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Foto", "Notas", "Galería", "Ajustes")
    Column(Modifier.fillMaxSize()) {
        TabRow(tab) { tabs.forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t) }) } }
        when (tab) {
            0 -> PhotoTab(store, shootOnStart)
            1 -> NotesTab()
            2 -> GalleryTab()
            else -> SettingsTab(store, onUnpaired)
        }
    }
}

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
            withContext(Dispatchers.IO) {
                val bytes = shot.readBytes()
                val id = UUID.randomUUID().toString()
                runCatching { LocalFiles.saveToGallery(ctx, bytes, "naranjita_enviada_${System.currentTimeMillis()}.jpg") }
                LocalFiles.saveSentThumb(ctx, bytes)
                val out = File(LocalFiles.outbox(ctx), "$id.jpg")
                shot.copyTo(out, overwrite = true); shot.delete()
                Scheduler.send(ctx, id, out.path)
            }
            store.lastSentTs = System.currentTimeMillis()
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

@Composable
fun NotesTab() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val notes by remember { Cloud.notesFlow(ctx) }.collectAsState(initial = LocalFiles.readNotes(ctx))
    var editing by remember { mutableStateOf<Note?>(null) }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(notes, key = { it.id }) { n ->
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(NOTE_COLORS[n.color.coerceIn(0, NOTE_COLORS.lastIndex)])
                    .clickable { editing = n }.padding(14.dp)) {
                    Text(n.text, color = androidx.compose.ui.graphics.Color.Black)
                }
            }
        }
        FloatingActionButton(onClick = { editing = Note(UUID.randomUUID().toString(), "", 0, 0) },
            Modifier.align(Alignment.BottomEnd).padding(20.dp)) { Text("＋") }
    }
    editing?.let { n ->
        var text by remember(n.id) { mutableStateOf(n.text) }
        var color by remember(n.id) { mutableIntStateOf(n.color) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (n.text.isEmpty()) "Nueva nota" else "Editar nota") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), minLines = 3)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NOTE_COLORS.forEachIndexed { i, c ->
                            Box(Modifier.size(if (i == color) 36.dp else 28.dp).clip(CircleShape).background(c).clickable { color = i })
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (text.isNotBlank()) scope.launch { runCatching { Cloud.saveNote(ctx, n.copy(text = text.trim(), color = color)) } }
                    editing = null
                }) { Text("Guardar") }
            },
            dismissButton = {
                Row {
                    if (n.text.isNotEmpty()) TextButton(onClick = { scope.launch { runCatching { Cloud.deleteNote(ctx, n.id) } }; editing = null }) { Text("Borrar") }
                    TextButton(onClick = { editing = null }) { Text("Cancelar") }
                }
            },
        )
    }
}

@Composable
fun GalleryTab() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var photos by remember { mutableStateOf<List<GalleryPhoto>?>(null) }
    // Al volver del visor (donde se puede borrar) se vuelve a leer.
    LifecycleResumeEffect(Unit) {
        val job = scope.launch { photos = withContext(Dispatchers.IO) { LocalFiles.gallery(ctx) } }
        onPauseOrDispose { job.cancel() }
    }
    val list = photos ?: return
    if (list.isEmpty()) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Todavía no hay fotos") }
        return
    }
    LazyVerticalGrid(
        GridCells.Fixed(3), Modifier.fillMaxSize().padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        gridItems(list, key = { it.uri.toString() }) { p -> GalleryCell(p) }
    }
}

@Composable
private fun GalleryCell(p: GalleryPhoto) {
    val ctx = LocalContext.current
    val thumb by produceState<Bitmap?>(null, p.uri) {
        value = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.loadThumbnail(p.uri, Size(360, 360), null) }.getOrNull() }
    }
    Box(Modifier.aspectRatio(1f).clickable {
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(p.uri, "image/jpeg").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { ctx.startActivity(view) }
    }) {
        thumb?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (p.sent) Text("↑", Modifier.align(Alignment.TopEnd).background(androidx.compose.ui.graphics.Color(0x99000000)).padding(horizontal = 6.dp),
            color = androidx.compose.ui.graphics.Color.White)
    }
}

@Composable
fun SettingsTab(store: Store, onUnpaired: () -> Unit) {
    val ctx = LocalContext.current
    var showQr by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var hours by remember { mutableIntStateOf(store.reminderHours) }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Recordatorio de foto (entre 9:00 y 21:00)", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to "No", 2 to "2 h", 4 to "4 h", 8 to "8 h").forEach { (h, label) ->
                FilterChip(hours == h, { hours = h; store.reminderHours = h; Scheduler.applyReminders(ctx) }, { Text(label) })
            }
        }
        OutlinedButton(onClick = { showQr = !showQr }) { Text(if (showQr) "Ocultar QR" else "Mostrar QR de emparejamiento") }
        if (showQr) QrCard(store)
        OutlinedButton(onClick = { Scheduler.syncNow(ctx) }) { Text("Sincronizar ahora") }
        OutlinedButton(onClick = { confirm = true }) { Text("Desvincular pareja") }
        Text("Versión ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall)
        Text("Si el widget tarda en actualizarse, quita a la app de la optimización de batería.", style = MaterialTheme.typography.bodySmall)
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("¿Desvincular?") },
        text = { Text("Se borra la clave de este teléfono. Para volver a ver el historial cifrado tendrán que emparejarse con el mismo QR.") },
        confirmButton = { TextButton(onClick = { store.unpair(); confirm = false; onUnpaired() }) { Text("Desvincular") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
    )
}

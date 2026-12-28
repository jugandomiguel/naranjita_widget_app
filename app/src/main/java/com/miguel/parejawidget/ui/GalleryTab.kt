package com.miguel.parejawidget.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.Size
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as rowItems
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import android.graphics.BitmapFactory
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.data.Drafts
import com.miguel.parejawidget.data.GalleryPhoto
import com.miguel.parejawidget.data.LocalFiles
import com.miguel.parejawidget.data.dayLabel
import com.miguel.parejawidget.data.durationLabel
import com.miguel.parejawidget.data.memories
import com.miguel.parejawidget.data.publishedTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Filter(val label: String) { ALL("Todo"), PHOTOS("Fotos"), DRAWINGS("Dibujos") }

/** Fotos, videos y dibujos juntos. [onDraw] abre el editor encima de una imagen. */
@Composable
fun GalleryTab(
    mediaVersion: Int, avatarVersion: Int, draftsVersion: Int,
    onDrafts: (List<Drafts.Info>) -> Unit, onDraw: (GalleryPhoto) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var all by remember { mutableStateOf<List<GalleryPhoto>?>(null) }
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    var selected by remember { mutableStateOf<GalleryPhoto?>(null) }
    var saved by remember { mutableStateOf<List<Drafts.Info>>(emptyList()) }
    suspend fun load() = withContext(Dispatchers.IO) {
        saved = Drafts.list(ctx)
        all = LocalFiles.all(ctx)
    }
    fun open(p: GalleryPhoto) { selected = p }
    val me = remember(avatarVersion) { LocalFiles.avatar(ctx, true) }
    val partner = remember(avatarVersion) { LocalFiles.avatar(ctx, false) }
    fun face(p: GalleryPhoto) = when { p.sent -> me; p.former -> null; else -> partner }
    // Al volver del visor (donde se puede borrar) se vuelve a leer.
    LifecycleResumeEffect(Unit) {
        val job = scope.launch { load() }
        onPauseOrDispose { job.cancel() }
    }
    LaunchedEffect(mediaVersion, draftsVersion) { load() }
    val loaded = all ?: return
    // Si se borró desde la galería del teléfono, se cierra el visor.
    LaunchedEffect(loaded) { if (loaded.none { it.uri == selected?.uri }) selected = null }
    // Cada filtro se calcula la primera vez que se usa, fuera del hilo de la pantalla, y se guarda; mientras llega
    // se sigue viendo el anterior. Se vacía cuando la galería se vuelve a leer.
    val views = remember(loaded) { mutableMapOf<Filter, GalleryView>() }
    var shown by remember { mutableStateOf<Pair<Filter, GalleryView>?>(null) }
    LaunchedEffect(loaded, filter) {
        val v = views[filter] ?: withContext(Dispatchers.Default) { GalleryView.of(loaded, filter) }.also { views[filter] = it }
        shown = filter to v
    }
    val (shownFilter, view) = shown ?: return
    val list = view.list
    val past = view.past
    val days = view.days
    val partnerName = remember(avatarVersion) { Store(ctx).partnerDisplay.ifBlank { "Pareja" } }
    // Cada filtro conserva su posición.
    val gridStates = remember { mutableMapOf<Filter, LazyGridState>() }
    val gridState = gridStates.getOrPut(shownFilter) { LazyGridState() }
    LazyVerticalGrid(
        GridCells.Fixed(3), Modifier.fillMaxSize().padding(4.dp), state = gridState,
        contentPadding = PaddingValues(bottom = MenuSpace),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item(key = "filtro", span = { GridItemSpan(maxLineSpan) }) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Filter.entries.forEachIndexed { i, f ->
                    SegmentedButton(
                        filter == f, { filter = f }, SegmentedButtonDefaults.itemShape(i, Filter.entries.size),
                    ) { Text(f.label) }
                }
            }
        }
        if (saved.isNotEmpty()) item(key = "borradores", span = { GridItemSpan(maxLineSpan) }) {
            val thumb = remember(saved.first().id, saved.first().ts) {
                runCatching { BitmapFactory.decodeFile(saved.first().thumb.path)?.asImageBitmap() }.getOrNull()
            }
            Card(
                Modifier.fillMaxWidth().clickable { onDrafts(saved) },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            ) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (thumb != null) Image(thumb, null, Modifier.size(52.dp).clip(MaterialTheme.shapes.small), contentScale = ContentScale.Crop)
                    else Text("✏️", Modifier.size(52.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineSmall)
                    Column(Modifier.weight(1f)) {
                        Text("Borradores · ${saved.size}", style = MaterialTheme.typography.titleSmall)
                        Text("Sigue donde lo dejaste", style = MaterialTheme.typography.bodySmall)
                    }
                    Text("›", style = MaterialTheme.typography.headlineMedium)
                }
            }
        }
        if (list.isEmpty()) item(key = "vacio", span = { GridItemSpan(maxLineSpan) }) {
            Text(
                if (shownFilter == Filter.DRAWINGS) "Todavía no hay dibujos 🎨" else "Todavía no hay fotos",
                Modifier.fillMaxWidth().padding(top = 48.dp), textAlign = TextAlign.Center,
            )
        }
        if (past.isNotEmpty()) item(key = "recuerdos", span = { GridItemSpan(maxLineSpan) }) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    past.forEach { (label, group) ->
                        Text("$label · ${group.size}", style = MaterialTheme.typography.titleSmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            rowItems(group, key = { it.uri.toString() }) { p ->
                                Box(Modifier.size(96.dp)) { MediaCell(p, face(p), partnerName) { open(p) } }
                            }
                        }
                    }
                }
            }
        }
        days.forEach { (day, group) ->
            item(key = day, span = { GridItemSpan(maxLineSpan) }) {
                Text(day, Modifier.padding(start = 4.dp, top = 10.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall)
            }
            items(group, key = { it.uri.toString() }) { p ->
                MediaCell(p, face(p), partnerName) { open(p) }
            }
        }
    }
    selected?.let { p ->
        MediaViewer(list, p, onClose = { selected = null }, onDraw = { selected = null; onDraw(it) }, onDelete = {
            selected = null
            scope.launch {
                val deleted = withContext(Dispatchers.IO) { runCatching { LocalFiles.delete(ctx, it) }.isSuccess }
                if (!deleted) Toast.makeText(ctx, "No se pudo borrar", Toast.LENGTH_SHORT).show()
                load()
            }
        })
    }
}

/** Lo que se pinta para un filtro: la lista, los recuerdos y las fotos por día. */
private class GalleryView(
    val list: List<GalleryPhoto>, val past: List<Pair<String, List<GalleryPhoto>>>, val days: Map<String, List<GalleryPhoto>>,
) {
    companion object {
        fun of(all: List<GalleryPhoto>, filter: Filter): GalleryView {
            val list = if (filter == Filter.ALL) all else all.filter { it.drawing == (filter == Filter.DRAWINGS) }
            val now = System.currentTimeMillis()
            return GalleryView(list, memories(list, { it.ts }, now), list.groupBy { dayLabel(it.ts, now) })
        }
    }
}

private object ThumbCache {
    private val cache = object : android.util.LruCache<android.net.Uri, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: android.net.Uri, value: Bitmap) = value.allocationByteCount
    }
    fun get(uri: android.net.Uri): Bitmap? = cache.get(uri)
    fun put(uri: android.net.Uri, bmp: Bitmap) { cache.put(uri, bmp) }
}

/** Miniatura cuadrada con la foto de perfil de quien la envió. */
@Composable
fun MediaCell(p: GalleryPhoto, avatar: Bitmap?, partnerName: String, onClick: () -> Unit) {
    val ctx = LocalContext.current
    // Con caché en memoria: al cambiar de filtro las celdas se vuelven a crear y no deben releer cada miniatura.
    val thumb by produceState(ThumbCache.get(p.uri), p.uri) {
        if (value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching { ctx.contentResolver.loadThumbnail(p.uri, Size(360, 360), null) }.getOrNull()
        }?.also { ThumbCache.put(p.uri, it) }
    }
    Box(Modifier.aspectRatio(1f).clip(MaterialTheme.shapes.small).clickable(onClick = onClick)) {
        thumb?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (p.video) PlayBadge(40.dp, Modifier.align(Alignment.Center))
        Text(
            remember(p.ts) { publishedTime(p.ts) },
            Modifier.align(Alignment.BottomStart).padding(4.dp).clip(CircleShape)
                .background(Color(0x99000000)).padding(horizontal = 6.dp, vertical = 2.dp),
            color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1,
        )
        if (p.duration > 0) Text(
            durationLabel(p.duration),
            Modifier.align(Alignment.TopStart).padding(4.dp).clip(CircleShape)
                .background(Color(0x99000000)).padding(horizontal = 6.dp, vertical = 2.dp),
            color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1,
        )
        val name = when { p.sent -> "Yo"; p.former -> "?"; else -> partnerName }
        Avatar(avatar, name, 28.dp, Modifier.align(Alignment.BottomEnd).padding(4.dp))
    }
}

/** Abre la foto o el video en el visor del teléfono. */
fun openMedia(ctx: Context, p: GalleryPhoto) {
    val view = Intent(Intent.ACTION_VIEW).setDataAndType(p.uri, if (p.video) "video/mp4" else "image/jpeg")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { ctx.startActivity(view) }
}

/** Marca de video; el fondo oscuro la mantiene visible sobre imágenes claras. */
@Composable
fun PlayBadge(size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(CircleShape).background(Color(0x99000000)), Alignment.Center) {
        Text("▶", color = Color.White, style = MaterialTheme.typography.titleMedium)
    }
}

/** Círculo con la foto de perfil; sin foto, la inicial. */
@Composable
fun Avatar(bmp: Bitmap?, name: String, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.primary).border(1.5.dp, Color.White, CircleShape),
        Alignment.Center,
    ) {
        if (bmp != null) Image(bmp.asImageBitmap(), name, Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop)
        else Text(
            name.take(1), color = Color.White,
            style = if (size > 56.dp) MaterialTheme.typography.displaySmall else MaterialTheme.typography.labelMedium,
        )
    }
}

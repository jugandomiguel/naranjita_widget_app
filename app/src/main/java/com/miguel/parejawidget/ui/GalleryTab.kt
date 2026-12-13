package com.miguel.parejawidget.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as rowItems
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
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
import com.miguel.parejawidget.data.GalleryPhoto
import com.miguel.parejawidget.data.LocalFiles
import com.miguel.parejawidget.data.dayLabel
import com.miguel.parejawidget.data.memories
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun GalleryTab(mediaVersion: Int, avatarVersion: Int) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var photos by remember { mutableStateOf<List<GalleryPhoto>?>(null) }
    // Los recuerdos incluyen los dibujos, que no salen en la cuadrícula.
    var drawings by remember { mutableStateOf<List<GalleryPhoto>>(emptyList()) }
    suspend fun load() = withContext(Dispatchers.IO) {
        drawings = LocalFiles.drawings(ctx)
        photos = LocalFiles.gallery(ctx)
    }
    val me = remember(avatarVersion) { LocalFiles.avatar(ctx, true) }
    val partner = remember(avatarVersion) { LocalFiles.avatar(ctx, false) }
    // Al volver del visor (donde se puede borrar) se vuelve a leer.
    LifecycleResumeEffect(Unit) {
        val job = scope.launch { load() }
        onPauseOrDispose { job.cancel() }
    }
    LaunchedEffect(mediaVersion) { load() }
    val list = photos ?: return
    val past = remember(list, drawings) {
        memories((list + drawings).sortedByDescending { it.ts }, { it.ts }, System.currentTimeMillis())
    }
    if (list.isEmpty() && past.isEmpty()) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Todavía no hay fotos") }
        return
    }
    val days = remember(list) {
        val now = System.currentTimeMillis()
        list.groupBy { dayLabel(it.ts, now) }
    }
    LazyVerticalGrid(
        GridCells.Fixed(3), Modifier.fillMaxSize().padding(4.dp),
        contentPadding = PaddingValues(bottom = MenuSpace),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (past.isNotEmpty()) item(key = "recuerdos", span = { GridItemSpan(maxLineSpan) }) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    past.forEach { (label, group) ->
                        Text("$label · ${group.size}", style = MaterialTheme.typography.titleSmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            rowItems(group, key = { it.uri.toString() }) { p ->
                                Box(Modifier.size(96.dp)) { MediaCell(p, if (p.sent) me else partner) { openMedia(ctx, p) } }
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
                MediaCell(p, if (p.sent) me else partner) { openMedia(ctx, p) }
            }
        }
    }
}

/** Miniatura cuadrada con la foto de perfil de quien la envió. */
@Composable
fun MediaCell(p: GalleryPhoto, avatar: Bitmap?, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val thumb by produceState<Bitmap?>(null, p.uri) {
        value = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.loadThumbnail(p.uri, Size(360, 360), null) }.getOrNull() }
    }
    Box(Modifier.aspectRatio(1f).clip(MaterialTheme.shapes.small).clickable(onClick = onClick)) {
        thumb?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (p.video) PlayBadge(40.dp, Modifier.align(Alignment.Center))
        val name = if (p.sent) "Yo" else remember { Store(ctx).partnerName.ifBlank { "Pareja" } }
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
        else Text(name.take(1), color = Color.White, style = MaterialTheme.typography.labelMedium)
    }
}

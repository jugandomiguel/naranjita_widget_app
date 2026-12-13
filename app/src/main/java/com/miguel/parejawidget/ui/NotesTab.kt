package com.miguel.parejawidget.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.miguel.parejawidget.data.GalleryPhoto
import com.miguel.parejawidget.data.LocalFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Dibujos enviados y recibidos. [onDraw] abre el editor, vacío o encima de uno de ellos. */
@Composable
fun NotesTab(mediaVersion: Int, avatarVersion: Int, onDraw: (GalleryPhoto?) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var drawings by remember { mutableStateOf<List<GalleryPhoto>>(emptyList()) }
    var selected by remember { mutableStateOf<GalleryPhoto?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val me = remember(avatarVersion) { LocalFiles.avatar(ctx, true) }
    val partner: Bitmap? = remember(avatarVersion) { LocalFiles.avatar(ctx, false) }
    LifecycleResumeEffect(Unit) { reload++; onPauseOrDispose { } }
    LaunchedEffect(mediaVersion, reload) { drawings = withContext(Dispatchers.IO) { LocalFiles.drawings(ctx) } }

    Box(Modifier.fillMaxSize()) {
        if (drawings.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Todavía no hay dibujos 🎨") }
        else LazyVerticalGrid(
            GridCells.Fixed(2), Modifier.fillMaxSize().padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(drawings, key = { it.uri.toString() }) { d -> MediaCell(d, if (d.sent) me else partner) { selected = d } }
        }
        ExtendedFloatingActionButton(onClick = { onDraw(null) }, Modifier.align(Alignment.BottomEnd).padding(20.dp)) {
            Text("✏️ Dibujar")
        }
    }
    selected?.let { d ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(if (d.sent) "Tu dibujo" else "Dibujo de tu pareja") },
            confirmButton = { TextButton(onClick = { selected = null; scope.launch { onDraw(d) } }) { Text("Dibujar encima") } },
            dismissButton = { TextButton(onClick = { selected = null; openMedia(ctx, d) }) { Text("Ver") } },
        )
    }
}

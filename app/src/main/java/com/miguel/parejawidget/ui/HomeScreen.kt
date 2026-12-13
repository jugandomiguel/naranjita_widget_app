package com.miguel.parejawidget.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.data.Cloud
import com.miguel.parejawidget.data.LocalFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(store: Store, shootOnStart: Boolean, onUnpaired: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    // Cambia cuando llega o se elige una foto de perfil, para volver a leerlas.
    var avatarVersion by remember { mutableIntStateOf(0) }
    // Cambia cuando llega una foto, video o dibujo.
    var mediaVersion by remember { mutableIntStateOf(0) }
    var drawing by rememberSaveable { mutableStateOf(false) }
    DisposableEffect(Unit) {
        var profiles: com.google.firebase.firestore.ListenerRegistration? = null
        var photos: com.google.firebase.firestore.ListenerRegistration? = null
        scope.launch {
            runCatching {
                Cloud.ensureAuth()
                profiles = Cloud.listenProfiles(ctx) { avatarVersion++ }
                // Mientras la app está abierta, escucha fichas nuevas en vivo, sea cual sea la pestaña.
                photos = Cloud.listenPhotos(ctx) { docs ->
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            runCatching { Cloud.processPhotos(ctx, docs) { mediaVersion++ } }
                        }
                        mediaVersion++
                    }
                }
            }
            // Si la foto propia se eligió cuando no se pudo subir, se reintenta al abrir.
            if (!store.avatarUploaded) LocalFiles.avatarBytes(ctx)?.let {
                runCatching { Cloud.saveProfile(ctx, it) }.onSuccess { store.avatarUploaded = true }
            }
        }
        onDispose { profiles?.remove(); photos?.remove() }
    }
    val tabs = listOf("📷" to "Foto", "🎨" to "Notas", "🖼️" to "Galería", "⚙️" to "Ajustes")
    val pager = rememberPagerState { tabs.size }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f)) { page -> when (page) {
                0 -> PhotoTab(store, shootOnStart, mediaVersion)
                1 -> NotesTab(mediaVersion, avatarVersion) { base ->
                    scope.launch {
                        val photo = base?.let { withContext(Dispatchers.IO) { runCatching { loadPhoto(ctx, it.uri) }.getOrNull() } }
                        DrawSession.start(photo)
                        drawing = true
                    }
                }
                2 -> GalleryTab(mediaVersion, avatarVersion)
                else -> SettingsTab(store, onUnpaired) { avatarVersion++ }
            } }
            // Los márgenes del sistema ya los pone la actividad.
            NavigationBar(windowInsets = WindowInsets(0, 0, 0, 0)) {
                tabs.forEachIndexed { i, (icon, label) ->
                    NavigationBarItem(
                        selected = pager.currentPage == i,
                        onClick = { scope.launch { pager.animateScrollToPage(i) } },
                        icon = { Text(icon) },
                        label = { Text(label) },
                    )
                }
            }
        }
        // Encima de todo, para que deslizar al dibujar no cambie de pestaña.
        if (drawing) Surface(Modifier.fillMaxSize()) { DrawScreen(store) { drawing = false } }
    }
}

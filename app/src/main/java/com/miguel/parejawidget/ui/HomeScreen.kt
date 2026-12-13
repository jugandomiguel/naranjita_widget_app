package com.miguel.parejawidget.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.miguel.parejawidget.R
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.data.GalleryPhoto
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
    val tabs = listOf(
        MenuTab(R.drawable.ic_home, "Foto"), MenuTab(R.drawable.ic_draw, "Notas"),
        MenuTab(R.drawable.ic_gallery, "Galería"), MenuTab(R.drawable.ic_settings, "Ajustes"),
    )
    val pager = rememberPagerState { tabs.size }
    var status by remember { mutableStateOf("") }
    val sender = rememberSender(store) { status = it }
    // Una sola vez: al rotar o volver no se abre de nuevo.
    var shotOpened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (shootOnStart && !shotOpened) { shotOpened = true; sender.photo() } }
    fun draw(base: GalleryPhoto?) {
        scope.launch {
            val photo = base?.let { withContext(Dispatchers.IO) { runCatching { loadPhoto(ctx, it.uri) }.getOrNull() } }
            DrawSession.start(photo)
            drawing = true
        }
    }
    // Al enviar se muestra la pestaña Foto, que es donde se ve el avance.
    fun send(open: () -> Unit) { scope.launch { pager.scrollToPage(0) }; open() }
    Box(Modifier.fillMaxSize()) {
        HorizontalPager(pager, Modifier.fillMaxSize()) { page -> when (page) {
            0 -> PhotoTab(store, status, { status = it }, mediaVersion)
            1 -> NotesTab(mediaVersion, avatarVersion) { draw(it) }
            2 -> GalleryTab(mediaVersion, avatarVersion)
            else -> SettingsTab(store, onUnpaired) { avatarVersion++ }
        } }
        FloatingMenu(
            tabs, pager.currentPage,
            listOf(
                MenuAction(R.drawable.ic_camera, "Foto") { send(sender.photo) },
                MenuAction(R.drawable.ic_video, "Video") { send(sender.video) },
                MenuAction(R.drawable.ic_gallery, "Desde la galería") { send(sender.gallery) },
                MenuAction(R.drawable.ic_draw, "Dibujar") { draw(null) },
            ),
        ) { scope.launch { pager.animateScrollToPage(it) } }
        // Encima de todo, para que deslizar al dibujar no cambie de pestaña.
        if (drawing) Surface(Modifier.fillMaxSize()) { DrawScreen(store) { drawing = false } }
    }
}

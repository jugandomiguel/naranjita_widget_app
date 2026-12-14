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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(store: Store, shootOnStart: Boolean, onUnpaired: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    // Cambia cuando cambia algo de los perfiles (foto o «Nosotros»), para volver a leerlos.
    var avatarVersion by remember { mutableIntStateOf(0) }
    // Cambia cuando llega una foto, video o dibujo.
    var mediaVersion by remember { mutableIntStateOf(0) }
    var drawing by rememberSaveable { mutableStateOf(false) }
    var editingUs by rememberSaveable { mutableStateOf(false) }
    var history by rememberSaveable { mutableStateOf(false) }
    DisposableEffect(Unit) {
        var profiles: com.google.firebase.firestore.ListenerRegistration? = null
        var photos: com.google.firebase.firestore.ListenerRegistration? = null
        scope.launch {
            runCatching {
                Cloud.ensureAuth()
                profiles = Cloud.listenProfiles(ctx) { docs ->
                    scope.launch { if (withContext(Dispatchers.IO) { Cloud.savePartner(ctx, docs) }) avatarVersion++ }
                }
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
        }
        onDispose { profiles?.remove(); photos?.remove() }
    }
    // Al vincular, la pareja necesita saber dónde avisar a este teléfono.
    LaunchedEffect(Unit) { runCatching { Cloud.registerPush(ctx) } }
    // Publica lo editado en «Nosotros», con una pausa para no subir cada letra; al abrir reintenta lo pendiente.
    LaunchedEffect(avatarVersion) {
        if (store.profileUploaded) return@LaunchedEffect
        delay(1_000)
        runCatching { Cloud.publishProfile(ctx) }
    }
    val tabs = listOf(
        MenuTab(R.drawable.ic_home, "Foto"),
        MenuTab(R.drawable.ic_gallery, "Galería"),
        MenuTab(R.drawable.ic_us, "Nosotros"), MenuTab(R.drawable.ic_settings, "Ajustes"),
    )
    val pager = rememberPagerState { tabs.size }
    var status by remember { mutableStateOf("") }
    val sender = rememberSender(store, { status = it }) { bytes, fromCamera ->
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { loadPhoto(bytes) } }
                .onSuccess { DrawSession.start(it, asPhoto = true, original = bytes, fromCamera = fromCamera); drawing = true }
                .onFailure { status = "No se pudo leer esa imagen" }
        }
    }
    // Una sola vez: al rotar o volver no se abre de nuevo.
    var shotOpened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (shootOnStart && !shotOpened) { shotOpened = true; sender.photo() } }
    fun draw(base: GalleryPhoto?) {
        scope.launch {
            val photo = base?.let { withContext(Dispatchers.IO) { runCatching { loadPhoto(ctx, it.uri) }.getOrNull() } }
            // Encima de una foto sigue siendo foto; encima de un dibujo, dibujo.
            DrawSession.start(photo, asPhoto = base?.drawing == false)
            drawing = true
        }
    }
    // Al enviar se muestra la pestaña Foto, que es donde se ve el avance.
    fun send(open: () -> Unit) { scope.launch { pager.scrollToPage(0) }; open() }
    Box(Modifier.fillMaxSize()) {
        // Todas quedan armadas: cambiar de pestaña no vuelve a construirlas ni a leer la galería.
        Column(Modifier.fillMaxSize()) {
        UpdateCard()
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), beyondViewportPageCount = tabs.size - 1) { page -> when (page) {
            0 -> PhotoTab(store, status, { status = it }, mediaVersion)
            1 -> GalleryTab(mediaVersion, avatarVersion) { draw(it) }
            2 -> UsTab(store, avatarVersion, { avatarVersion++ }, { editingUs = true }) { history = true }
            else -> SettingsTab(store, onUnpaired)
        } }
        }
        FloatingMenu(
            tabs, pager.currentPage,
            listOf(
                MenuAction(R.drawable.ic_camera, "Foto") { send(sender.photo) },
                MenuAction(R.drawable.ic_video, "Video") { send(sender.video) },
                MenuAction(R.drawable.ic_gallery, "Desde la galería") { send(sender.gallery) },
                MenuAction(R.drawable.ic_draw, "Dibujar") { draw(null) },
            ),
        ) { scope.launch { pager.scrollToPage(it) } }
        if (editingUs) Surface(Modifier.fillMaxSize()) { UsEdit(store, avatarVersion, { avatarVersion++ }) { editingUs = false } }
        if (history) Surface(Modifier.fillMaxSize()) { UsHistory(store, avatarVersion) { history = false } }
        // Encima de todo, para que deslizar al dibujar no cambie de pestaña.
        if (drawing) Surface(Modifier.fillMaxSize()) { DrawScreen(store) { drawing = false } }
    }
}

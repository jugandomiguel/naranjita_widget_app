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
import com.miguel.parejawidget.data.Drafts
import com.miguel.parejawidget.data.GalleryPhoto
import com.miguel.parejawidget.data.Cloud
import com.miguel.parejawidget.data.LocalFiles
import com.miguel.parejawidget.data.PartnerRestore
import com.miguel.parejawidget.data.ago
import com.miguel.parejawidget.widget.refreshWidgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(store: Store, shootOnStart: Boolean, openUs: Boolean, onUsOpened: () -> Unit, onUnpaired: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    // Cambia cuando cambia algo de los perfiles (foto o «Nosotros»), para volver a leerlos.
    var avatarVersion by remember { mutableIntStateOf(0) }
    // Cambia cuando llega una foto, video o dibujo.
    var mediaVersion by remember { mutableIntStateOf(0) }
    var drawing by rememberSaveable { mutableStateOf(false) }
    var editingUs by rememberSaveable { mutableStateOf(false) }
    var history by rememberSaveable { mutableStateOf(false) }
    var wishes by rememberSaveable { mutableStateOf(false) }
    DisposableEffect(Unit) {
        var profiles: com.google.firebase.firestore.ListenerRegistration? = null
        var photos: com.google.firebase.firestore.ListenerRegistration? = null
        var restores: com.google.firebase.firestore.ListenerRegistration? = null
        scope.launch {
            runCatching {
                Cloud.ensureAuth()
                restores = PartnerRestore.listen(ctx)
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
        onDispose { profiles?.remove(); photos?.remove(); restores?.remove() }
    }
    // Lo que se recupera del teléfono de la pareja se recoge según llega.
    LaunchedEffect(Unit) {
        PartnerRestore.requests.map { all -> all.firstOrNull { it.requester == store.deviceId } }.distinctUntilChanged().collect {
            withContext(Dispatchers.IO) { runCatching { PartnerRestore.collectNow(ctx) } }
        }
    }
    val restored by PartnerRestore.saved.collectAsState()
    LaunchedEffect(restored) { if (restored > 0) mediaVersion++ }
    // Al vincular, la pareja necesita saber dónde avisar a este teléfono.
    LaunchedEffect(Unit) { runCatching { Cloud.registerPush(ctx) } }
    // Publica lo editado en «Nosotros», con una pausa para no subir cada letra; al abrir reintenta lo pendiente.
    LaunchedEffect(avatarVersion) {
        // El widget «Nosotros» enseña lo del perfil, se haya cambiado aquí o en el otro teléfono.
        runCatching { refreshWidgets(ctx) }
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
    LaunchedEffect(openUs) {
        if (!openUs) return@LaunchedEffect
        // Lo que esté abierto encima taparía la pestaña; un dibujo a medias no se toca.
        editingUs = false; history = false; wishes = false
        pager.scrollToPage(2)
        onUsOpened()
    }
    var status by remember { mutableStateOf("") }
    // Con el máximo de borradores, uno nuevo borraría el más viejo: se avisa antes de abrirlo.
    var full by remember { mutableStateOf<Pair<Drafts.Info, () -> Unit>?>(null) }
    suspend fun startNew(start: () -> Unit) {
        val saved = withContext(Dispatchers.IO) { Drafts.list(ctx) }
        if (saved.size >= Drafts.MAX) full = saved.last() to start else start()
    }
    val sender = rememberSender(store, { status = it }) { bytes, fromCamera ->
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { loadPhoto(bytes) } }
                .onSuccess { startNew { DrawSession.start(it, asPhoto = true, original = bytes, fromCamera = fromCamera); drawing = true } }
                .onFailure { status = "No se pudo leer esa imagen" }
        }
    }
    // Una sola vez: al rotar o volver no se abre de nuevo.
    var shotOpened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (shootOnStart && !shotOpened) { shotOpened = true; sender.photo() } }
    // Borradores guardados: si hay, «Dibujar» los ofrece antes de abrir un lienzo en blanco.
    var drafts by remember { mutableStateOf<List<Drafts.Info>?>(null) }
    var draftsVersion by remember { mutableIntStateOf(0) }
    // Tras reiniciarse la app con el editor abierto, se recupera el último borrador.
    LaunchedEffect(Unit) {
        if (!drawing || DrawSession.active) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            Drafts.list(ctx).firstNotNullOfOrNull { info -> Drafts.load(ctx, info.id)?.let { info.id to it } }
        }
        if (loaded != null) DrawSession.restore(loaded.first, loaded.second) else drawing = false
    }
    fun openDraft(info: Drafts.Info) {
        drafts = null
        scope.launch {
            val loaded = withContext(Dispatchers.IO) { Drafts.load(ctx, info.id) }
            if (loaded != null) { DrawSession.restore(info.id, loaded); drawing = true }
            else { withContext(Dispatchers.IO) { Drafts.delete(ctx, info.id) }; status = "No se pudo abrir ese borrador" }
        }
    }
    fun draw(base: GalleryPhoto?) {
        scope.launch {
            val photo = base?.let { withContext(Dispatchers.IO) { runCatching { loadPhoto(ctx, it.uri) }.getOrNull() } }
            // Encima de una foto sigue siendo foto; encima de un dibujo, dibujo.
            startNew { DrawSession.start(photo, asPhoto = base?.drawing == false); drawing = true }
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
            1 -> GalleryTab(mediaVersion, avatarVersion, draftsVersion, { drafts = it }) { draw(it) }
            2 -> UsTab(store, avatarVersion, { avatarVersion++ }, { editingUs = true }, { history = true }, { wishes = true })
            else -> SettingsTab(store, onUnpaired)
        } }
        }
        FloatingMenu(
            tabs, pager.currentPage,
            listOf(
                MenuAction(R.drawable.ic_camera, "Foto") { send(sender.photo) },
                MenuAction(R.drawable.ic_video, "Video") { send(sender.video) },
                MenuAction(R.drawable.ic_gallery, "Desde la galería") { send(sender.gallery) },
                MenuAction(R.drawable.ic_draw, "Dibujar") {
                    scope.launch {
                        val saved = withContext(Dispatchers.IO) { Drafts.list(ctx) }
                        if (saved.isEmpty()) draw(null) else drafts = saved
                    }
                },
            ),
        ) { scope.launch { pager.scrollToPage(it) } }
        if (editingUs) Surface(Modifier.fillMaxSize()) { UsEdit(store, avatarVersion, { avatarVersion++ }) { editingUs = false } }
        if (history) Surface(Modifier.fillMaxSize()) { UsHistory(store, avatarVersion) { history = false } }
        if (wishes) Surface(Modifier.fillMaxSize()) { UsWishes(store, avatarVersion, { avatarVersion++ }) { wishes = false } }
        // Encima de todo, para que deslizar al dibujar no cambie de pestaña.
        if (drawing && DrawSession.active) Surface(Modifier.fillMaxSize()) { DrawScreen(store) { drawing = false; draftsVersion++ } }
        if (!drawing) RestoreConsent(store)
        full?.let { (oldest, start) ->
            AlertDialog(
                onDismissRequest = { full = null },
                title = { Text("Ya tienes ${Drafts.MAX} borradores") },
                text = { Text("Al guardarse este, se borrará el más viejo (guardado ${ago(oldest.ts)}). Si no quieres perderlo, bórralo o termínalo antes.") },
                confirmButton = { TextButton(onClick = { full = null; start() }) { Text("Seguir") } },
                dismissButton = { TextButton(onClick = { full = null }) { Text("Cancelar") } },
            )
        }
        drafts?.let { list ->
            DraftsDialog(
                list, onOpen = { openDraft(it) },
                onDelete = { info ->
                    scope.launch {
                        withContext(Dispatchers.IO) { Drafts.delete(ctx, info.id) }
                        drafts = list.filter { it.id != info.id }.takeIf { it.isNotEmpty() }
                        draftsVersion++
                    }
                },
                onNew = { drafts = null; draw(null) }, onDismiss = { drafts = null },
            )
        }
    }
}

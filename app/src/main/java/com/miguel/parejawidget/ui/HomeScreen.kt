package com.miguel.parejawidget.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.data.Cloud
import com.miguel.parejawidget.data.LocalFiles
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(store: Store, shootOnStart: Boolean, onUnpaired: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    // Cambia cuando llega o se elige una foto de perfil, para volver a leerlas.
    var avatarVersion by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        var reg: com.google.firebase.firestore.ListenerRegistration? = null
        scope.launch {
            runCatching {
                Cloud.ensureAuth()
                reg = Cloud.listenProfiles(ctx) { avatarVersion++ }
            }
            // Si la foto propia se eligió cuando no se pudo subir, se reintenta al abrir.
            if (!store.avatarUploaded) LocalFiles.avatarBytes(ctx)?.let {
                runCatching { Cloud.saveProfile(ctx, it) }.onSuccess { store.avatarUploaded = true }
            }
        }
        onDispose { reg?.remove() }
    }
    val tabs = listOf("Foto", "Notas", "Galería", "Ajustes")
    val pager = rememberPagerState { tabs.size }
    Column(Modifier.fillMaxSize()) {
        TabRow(pager.currentPage) {
            tabs.forEachIndexed { i, t -> Tab(pager.currentPage == i, { scope.launch { pager.animateScrollToPage(i) } }, text = { Text(t) }) }
        }
        HorizontalPager(pager, Modifier.fillMaxSize()) { page -> when (page) {
            0 -> PhotoTab(store, shootOnStart)
            1 -> NotesTab()
            2 -> GalleryTab(avatarVersion)
            else -> SettingsTab(store, onUnpaired) { avatarVersion++ }
        } }
    }
}

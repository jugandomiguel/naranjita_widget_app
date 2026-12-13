package com.miguel.parejawidget.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.miguel.parejawidget.BuildConfig
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.data.*
import com.miguel.parejawidget.work.Scheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsTab(store: Store, onUnpaired: () -> Unit, onAvatarChanged: () -> Unit) {
    val ctx = LocalContext.current
    var showQr by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var hours by remember { mutableIntStateOf(store.reminderHours) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = MenuSpace), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ProfilePhoto(store, onAvatarChanged)
        var keep by remember { mutableStateOf(store.keepOriginalVideo) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Guardar el video original", style = MaterialTheme.typography.titleSmall)
                Text("Al grabar desde la app. Apagado, solo se guarda la copia ligera que se envía.", style = MaterialTheme.typography.bodySmall)
            }
            Switch(keep, { keep = it; store.keepOriginalVideo = it })
        }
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
        confirmButton = { TextButton(onClick = { store.unpair(); LocalFiles.clearAvatars(ctx); confirm = false; onUnpaired() }) { Text("Desvincular") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
    )
}

@Composable
private fun ProfilePhoto(store: Store, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var avatar by remember { mutableStateOf(LocalFiles.avatar(ctx, true)) }
    var error by remember { mutableStateOf("") }
    var uploading by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            error = ""
            val jpeg = runCatching { withContext(Dispatchers.IO) { LocalFiles.makeAvatar(ctx, uri) } }
                .getOrElse { error = "No se pudo leer esa imagen"; return@launch }
            LocalFiles.saveAvatar(ctx, true, jpeg)
            avatar = LocalFiles.avatar(ctx, true)
            store.avatarUploaded = false
            onChanged()
            uploading = true
            runCatching { Cloud.saveProfile(ctx, jpeg) }
                .also { uploading = false }
                .onSuccess { store.avatarUploaded = true }
                .onFailure { error = "No se pudo compartir todavía; se reintenta al abrir la app (${it.message})" }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Avatar(avatar, "Yo", 56.dp)
        OutlinedButton(onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
            Text("Cambiar mi foto de perfil")
        }
    }
    if (uploading) ProgressLine("Subiendo tu foto de perfil…", -1)
    if (error.isNotEmpty()) Text(error, style = MaterialTheme.typography.bodySmall)
}

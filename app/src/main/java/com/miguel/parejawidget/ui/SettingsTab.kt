package com.miguel.parejawidget.ui

import android.net.ConnectivityManager
import androidx.work.WorkInfo
import androidx.work.WorkManager
import java.util.UUID
import kotlinx.coroutines.flow.flowOf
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

@Composable
fun SettingsTab(store: Store, onUnpaired: () -> Unit) {
    val ctx = LocalContext.current
    var showQr by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var hours by remember { mutableIntStateOf(store.reminderHours) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = MenuSpace), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Section("Apariencia")
        Text("Tema", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemeMode.entries.forEach {
                FilterChip(themeMode == it, { themeMode = it; store.theme = it.id }, { Text(it.label) })
            }
        }

        Section("Wi‑Fi y datos")
        NetworkRows(store, "Fotos y dibujos", video = false)
        NetworkRows(store, "Videos", video = true)
        var keepPhoto by remember { mutableStateOf(store.keepOriginalPhoto) }
        SwitchRow("Guardar la foto original", "Al enviar una foto editada, guarda también la de antes de editarla, en el álbum «Naranjita Originales».", keepPhoto) {
            keepPhoto = it; store.keepOriginalPhoto = it
        }
        var keep by remember { mutableStateOf(store.keepOriginalVideo) }
        SwitchRow("Guardar el video original", "Al grabar desde la app. Apagado, solo se guarda la copia ligera que se envía.", keep) {
            keep = it; store.keepOriginalVideo = it
        }

        Section("Fotos perdidas")
        RestorePhotos(store)

        Section("Avisos")
        var notify by remember { mutableStateOf(store.notifyIncoming) }
        SwitchRow("Avisar cuando llegue algo", "Con la app cerrada llega igual; si el teléfono la retiene, puede tardar.", notify) {
            notify = it; store.notifyIncoming = it
        }
        Text("Recordatorio de foto", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to "No", 2 to "2 h", 4 to "4 h", 6 to "6 h", 8 to "8 h").forEach { (h, label) ->
                FilterChip(hours == h, { hours = h; store.reminderHours = h; Scheduler.applyReminders(ctx) }, { Text(label) })
            }
        }
        if (hours > 0) {
            var from by remember { mutableIntStateOf(store.remindFrom) }
            var to by remember { mutableIntStateOf(store.remindTo) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Entre las")
                HourPicker(from) { from = it; store.remindFrom = it }
                Text("y las")
                HourPicker(to) { to = it; store.remindTo = it }
            }
        }

        Section("Pareja")
        OutlinedButton(onClick = { showQr = !showQr }) { Text(if (showQr) "Ocultar QR" else "Mostrar QR de emparejamiento") }
        if (showQr) QrCard(store)
        SaveBackup(store)
        OutlinedButton(onClick = { confirm = true }) { Text("Desvincular pareja") }

        Section("App")
        SyncButton()
        Text("Versión ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall)
        Text("Si el widget tarda en actualizarse, quita a la app de la optimización de batería.", style = MaterialTheme.typography.bodySmall)
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("¿Desvincular?") },
        text = { Text("Se borra la clave de este teléfono. Para volver a ver el historial cifrado tendrán que emparejarse con el mismo QR.") },
        confirmButton = { TextButton(onClick = { store.unpair(); PartnerRestore.forget(ctx); LocalFiles.clearPartnerAvatar(ctx); confirm = false; onUnpaired() }) { Text("Desvincular") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
    )
}

/** «Sincronizar ahora», diciendo en qué va. */
@Composable
private fun SyncButton() {
    val ctx = LocalContext.current
    var id by remember { mutableStateOf<UUID?>(null) }
    val info by remember(id) {
        id?.let { WorkManager.getInstance(ctx).getWorkInfoByIdFlow(it) } ?: flowOf(null)
    }.collectAsState(null)
    val waiting by Cloud.waiting.collectAsState()
    val state = info?.state
    val retrying = state == WorkInfo.State.ENQUEUED && (info?.runAttemptCount ?: 0) > 0
    val offline = state == WorkInfo.State.ENQUEUED && !retrying &&
        ctx.getSystemService(ConnectivityManager::class.java).activeNetwork == null
    val busy = id != null && !retrying && !offline && state?.isFinished != true
    OutlinedButton(onClick = { id = Scheduler.syncManual(ctx) }, enabled = !busy) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(if (busy) "Sincronizando…" else "Sincronizar ahora")
    }
    val message = when {
        offline -> "Sin conexión. Se sincronizará cuando vuelva."
        retrying -> "No se pudo sincronizar. Se reintentará sola."
        state == WorkInfo.State.SUCCEEDED -> if (waiting.isEmpty()) "Listo, todo al día ✓" else "Listo. Hay archivos esperando Wi‑Fi."
        state == WorkInfo.State.FAILED || state == WorkInfo.State.CANCELLED -> "No se pudo sincronizar"
        else -> null
    }
    message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
}

@Composable
private fun Section(title: String) {
    Text(title, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun SwitchRow(title: String, detail: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
        Switch(on, onChange)
    }
}

/** Con qué red sube y baja un tipo de archivo. */
@Composable
private fun NetworkRows(store: Store, title: String, video: Boolean) {
    val ctx = LocalContext.current
    Text(title, style = MaterialTheme.typography.titleSmall)
    listOf(true to "Subir", false to "Bajar").forEach { (upload, label) ->
        var wifi by remember { mutableStateOf(store.wifiOnly(video, upload)) }
        fun set(v: Boolean) {
            if (v == wifi) return
            wifi = v
            store.setWifiOnly(video, upload, v)
            // Lo que ya estaba esperando se rige por el ajuste nuevo.
            if (upload) Scheduler.resendPending(ctx) else Scheduler.syncNow(ctx)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, Modifier.width(48.dp), style = MaterialTheme.typography.bodySmall)
            FilterChip(!wifi, { set(false) }, { Text("Wi‑Fi y datos") })
            FilterChip(wifi, { set(true) }, { Text("Solo Wi‑Fi") })
        }
    }
}

@Composable
private fun HourPicker(hour: Int, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) { Text("$hour:00") }
        DropdownMenu(open, { open = false }) {
            (0..23).forEach { DropdownMenuItem({ Text("$it:00") }, { open = false; onPick(it) }) }
        }
    }
}

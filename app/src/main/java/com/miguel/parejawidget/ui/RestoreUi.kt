package com.miguel.parejawidget.ui

import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.data.Kind
import com.miguel.parejawidget.data.PartnerRestore
import com.miguel.parejawidget.data.RestoreItem
import com.miguel.parejawidget.data.RestoreRequest
import com.miguel.parejawidget.data.dayLabel
import com.miguel.parejawidget.data.tsFromName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Ajustes: pedir a la pareja lo que se borró aquí, y cómo va lo que se pide o se manda. */
@Composable
fun RestorePhotos(store: Store) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val requests by PartnerRestore.requests.collectAsState()
    val saved by PartnerRestore.saved.collectAsState()
    var doing by remember { mutableStateOf("") }
    val busy = doing.isNotEmpty()
    var error by remember { mutableStateOf("") }
    // Se vuelve a leer cuando cambia un pedido, se guarda algo o termina una acción.
    val at = remember(requests, saved, busy) { store.restoreAt }
    val got = remember(requests, saved, busy) { store.restoreGot }
    val result = remember(requests, saved, busy) { store.restoreResult }
    fun act(label: String, action: suspend () -> Unit) {
        doing = label; error = ""
        scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { action() }.isSuccess }
            doing = ""
            if (!ok) error = "No se pudo. Revisa la conexión y vuelve a intentarlo."
        }
    }
    val partner = store.partnerDisplay.ifBlank { "tu pareja" }
    val mine = requests.firstOrNull { it.requester == store.deviceId && it.at == at }
    Text(
        "Si se borraron de este teléfono, se pueden traer del de $partner. Tiene que aceptar, y las dos apps deben estar actualizadas.",
        style = MaterialTheme.typography.bodySmall,
    )
    if (at == 0L) OutlinedButton(onClick = { act("Pidiendo…") { PartnerRestore.ask(ctx) } }, enabled = !busy) {
        Text(if (busy) doing else "Recuperar del teléfono de $partner")
    } else {
        when (mine?.state) {
            RestoreRequest.ACCEPTED, RestoreRequest.DONE -> {
                ProgressLine("Recuperando $got de ${mine.total}…", if (mine.total > 0) (got * 100 / mine.total).coerceAtMost(100) else -1)
                Text("Llegan por tandas y solo con Wi‑Fi. Puedes cerrar la app.", style = MaterialTheme.typography.bodySmall)
            }
            else -> Text("Esperando a que $partner acepte en su teléfono.", style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(onClick = { act("Cancelando…") { PartnerRestore.cancelAsk(ctx) } }, enabled = !busy) { Text("Cancelar recuperación") }
    }
    if (at == 0L && result.isNotEmpty()) Text(result, style = MaterialTheme.typography.bodySmall)
    requests.firstOrNull { it.requester != store.deviceId && it.state == RestoreRequest.ACCEPTED }?.let { r ->
        val sending = remember(requests, saved, busy) { PartnerRestore.sending(ctx) }
        if (sending) {
            ProgressLine("Mandándole sus fotos: ${r.sent} de ${r.total}…", if (r.total > 0) r.sent * 100 / r.total else -1)
            OutlinedButton(onClick = { act("Un momento…") { PartnerRestore.stop(ctx, r) } }, enabled = !busy) { Text("Dejar de mandar") }
        }
    }
    if (error.isNotEmpty()) Text(error, style = MaterialTheme.typography.bodySmall)
}

/** El permiso: la pareja pide sus fotos. Tocar fuera lo deja para la próxima vez que se abra la app. */
@Composable
fun RestoreConsent(store: Store) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val requests by PartnerRestore.requests.collectAsState()
    var later by remember { mutableStateOf(0L) }
    val r = requests.firstOrNull { it.requester != store.deviceId && it.state == RestoreRequest.ASKED && it.at != later } ?: return
    var items by remember(r.at) { mutableStateOf<List<RestoreItem>?>(null) }
    var failed by remember(r.at) { mutableStateOf(false) }
    var busy by remember(r.at) { mutableStateOf(false) }
    var attempt by remember(r.at) { mutableIntStateOf(0) }
    LaunchedEffect(r.at, attempt) {
        failed = false
        items = withContext(Dispatchers.IO) { runCatching { PartnerRestore.review(ctx, r) }.getOrNull() }
        failed = items == null
    }
    fun answer(action: suspend () -> Unit) {
        busy = true
        scope.launch {
            failed = withContext(Dispatchers.IO) { runCatching { action() }.isFailure }
            busy = false
        }
    }
    val list = items
    AlertDialog(
        onDismissRequest = { later = r.at },
        title = { Text("${store.partnerDisplay.ifBlank { "Tu pareja" }} quiere recuperar sus fotos") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Se borraron de su teléfono y pide copias de las que se han mandado.")
                when {
                    failed -> Text("No se pudo. Revisa la conexión y vuelve a intentarlo.")
                    list == null -> ProgressLine("Buscando lo que le falta…", -1)
                    list.isEmpty() -> Text("No tienes nada que le falte.")
                    else -> {
                        val videos = list.count { it.kind == Kind.VIDEO }; val images = list.size - videos
                        val what = listOfNotNull(
                            if (images > 0) "$images ${if (images == 1) "foto o dibujo" else "fotos y dibujos"}" else null,
                            if (videos > 0) "$videos ${if (videos == 1) "video" else "videos"}" else null,
                        ).joinToString(" y ")
                        Text("Le mandarías $what (${Formatter.formatShortFileSize(ctx, list.sumOf { it.size })}).")
                        list.mapNotNull { tsFromName(it.name) }.minOrNull()?.let {
                            Text("Lo más antiguo: ${dayLabel(it, System.currentTimeMillis()).lowercase()}.")
                        }
                        Text("Se manda por Wi‑Fi, cifrado y poco a poco. En tu teléfono no se borra nada.")
                    }
                }
            }
        },
        confirmButton = {
            if (failed) TextButton(onClick = { attempt++ }, enabled = !busy) { Text("Reintentar") }
            else TextButton(onClick = { list?.let { answer { PartnerRestore.accept(ctx, r, it) } } }, enabled = list != null && !busy) {
                Text(if (list?.isEmpty() == true) "Entendido" else "Mandar")
            }
        },
        dismissButton = {
            if (list?.isNotEmpty() == true) TextButton(onClick = { answer { PartnerRestore.deny(ctx, r) } }, enabled = !busy) { Text("Rechazar") }
        },
    )
}

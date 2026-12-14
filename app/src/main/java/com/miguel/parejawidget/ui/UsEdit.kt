package com.miguel.parejawidget.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.miguel.parejawidget.R
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.data.LocalFiles
import com.miguel.parejawidget.data.Profile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Mis datos y la fecha de inicio, fuera de la pestaña para que en ella queden solo los dos. */
@Composable
fun UsEdit(store: Store, version: Int, onChanged: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val me = remember(version) { store.me }
    val myAvatar = remember(version) { LocalFiles.avatar(ctx, true) }
    var error by remember { mutableStateOf("") }
    var pickSince by remember { mutableStateOf(false) }
    var pickBirthday by remember { mutableStateOf(false) }
    BackHandler(onBack = onClose)

    fun edit(change: (Profile) -> Profile) {
        store.editMe(change)
        onChanged()
    }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            error = ""
            val jpeg = runCatching { withContext(Dispatchers.IO) { LocalFiles.makeAvatar(ctx, uri) } }
                .getOrElse { error = "No se pudo leer esa imagen"; return@launch }
            LocalFiles.saveAvatar(ctx, true, jpeg)
            edit { it }
        }
    }
    fun changePhoto() = pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onClick = onClose) { Icon(painterResource(R.drawable.ic_close), "Cerrar") }
            Text("Mis datos", style = MaterialTheme.typography.headlineSmall)
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Avatar(myAvatar, me.name.ifBlank { "Yo" }, 128.dp, Modifier.clickable { changePhoto() })
            TextButton(onClick = { changePhoto() }) { Text("Cambiar foto") }
            if (error.isNotEmpty()) Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        var name by remember { mutableStateOf(me.name) }
        OutlinedTextField(
            name, { v -> name = v.take(30); edit { it.copy(name = name.trim()) } }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Mi nombre") }, supportingText = { Text("Tu pareja lo ve.") },
        )
        var nickname by remember { mutableStateOf(store.partnerName) }
        OutlinedTextField(
            nickname, { nickname = it.take(30); store.partnerName = nickname.trim(); onChanged() }, Modifier.fillMaxWidth(),
            singleLine = true, label = { Text("Apodo de tu pareja") },
            supportingText = { Text("Solo en este teléfono. Vacío = el nombre que se puso.") },
        )
        OutlinedButton(onClick = { pickBirthday = true }, Modifier.fillMaxWidth()) {
            Text(if (me.birthday.isEmpty()) "Poner mi cumpleaños" else "Mi cumpleaños: ${longDate(me.birthday)}")
        }
        OutlinedButton(onClick = { pickSince = true }, Modifier.fillMaxWidth()) {
            Text(if (me.since.isEmpty()) "¿Desde cuándo están juntos?" else "Juntos desde el ${longDate(me.since)}")
        }
    }

    if (pickSince) DayPicker(me.since, future = false, { pickSince = false }) { d ->
        pickSince = false
        edit { it.copy(since = d, sinceAt = System.currentTimeMillis()) }
    }
    if (pickBirthday) DayPicker(me.birthday, future = false, { pickBirthday = false }) { d ->
        pickBirthday = false
        edit { it.copy(birthday = d) }
    }
}

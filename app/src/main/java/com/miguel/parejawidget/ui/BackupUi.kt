package com.miguel.parejawidget.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.data.Backup
import com.miguel.parejawidget.data.LocalFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Ajustes: pide la contraseña, cifra y deja elegir dónde guardar el archivo. */
@Composable
fun SaveBackup(store: Store) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var asking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var result by rememberSaveable { mutableStateOf("") }
    // Ya cifrada: puede guardarse en el estado mientras se elige la carpeta.
    var sealed by rememberSaveable { mutableStateOf<ByteArray?>(null) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val bytes = sealed; sealed = null
        if (uri == null || bytes == null) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching { ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(bytes) } }.isSuccess
            }
            result = if (saved) "Copia guardada. No olvides la contraseña: sin ella no se puede abrir."
            else "No se pudo guardar la copia"
        }
    }
    OutlinedButton(onClick = { result = ""; asking = true }, enabled = !busy) {
        Text(if (busy) "Cifrando…" else "Guardar copia del emparejamiento")
    }
    if (result.isNotEmpty()) Text(result, style = MaterialTheme.typography.bodySmall)
    if (asking) {
        var password by remember { mutableStateOf("") }
        var again by remember { mutableStateOf("") }
        val problem = when {
            password.length < Backup.MIN_PASSWORD -> "Mínimo ${Backup.MIN_PASSWORD} caracteres"
            password != again -> "Las dos deben ser iguales"
            else -> null
        }
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text("Contraseña de la copia") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Si la olvidas, la copia no sirve: no hay forma de recuperarla.")
                    PasswordField(password, "Contraseña") { password = it }
                    PasswordField(again, "Repítela") { again = it }
                    problem?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                TextButton(enabled = problem == null, onClick = {
                    asking = false; busy = true
                    scope.launch {
                        sealed = withContext(Dispatchers.Default) {
                            runCatching { store.backup(LocalFiles.avatarBytes(ctx))!!.seal(password) }.getOrNull()
                        }
                        busy = false
                        if (sealed == null) result = "No se pudo crear la copia" else create.launch("emparejamiento.naranjita")
                    }
                }) { Text("Elegir carpeta") }
            },
            dismissButton = { TextButton(onClick = { asking = false }) { Text("Cancelar") } },
        )
    }
}

/** Pantalla de inicio: elegir el archivo, poner la contraseña y volver a estar vinculado. */
@Composable
fun RestoreBackup(store: Store, onPaired: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var file by rememberSaveable { mutableStateOf<ByteArray?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    ctx.contentResolver.openInputStream(uri)!!.use { it.readNBytesCompat(Backup.MAX_BYTES) }
                }.getOrNull()
            }
            if (bytes != null && Backup.isBackup(bytes)) file = bytes
            else error = "Ese archivo no es una copia de Naranjita"
        }
    }
    TextButton(onClick = { error = ""; pick.launch(arrayOf("*/*")) }) { Text("Restaurar copia") }
    if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
    file?.let { bytes ->
        var password by remember { mutableStateOf("") }
        var wrong by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { if (!busy) file = null },
            title = { Text("Restaurar copia") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PasswordField(password, "Contraseña de la copia") { password = it; wrong = "" }
                    if (wrong.isNotEmpty()) Text(wrong, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(enabled = !busy && password.isNotEmpty(), onClick = {
                    busy = true
                    scope.launch {
                        val backup = withContext(Dispatchers.Default) { Backup.open(bytes, password) }
                        val restored = backup != null && runCatching {
                            backup.avatar?.let { LocalFiles.saveAvatar(ctx, true, it) }
                            store.restore(backup)
                        }.isSuccess
                        busy = false
                        if (restored) { file = null; onPaired() }
                        else wrong = if (backup == null) "La contraseña no es o el archivo está dañado"
                        else "No se pudo restaurar en este teléfono"
                    }
                }) { Text(if (busy) "Abriendo…" else "Restaurar") }
            },
            dismissButton = { TextButton(onClick = { file = null }, enabled = !busy) { Text("Cancelar") } },
        )
    }
}

/** Lee como mucho [max] bytes (InputStream.readNBytes no existe antes de Android 13). */
private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (out.size() < max) {
        val n = read(buffer, 0, minOf(buffer.size, max - out.size()))
        if (n < 0) break
        out.write(buffer, 0, n)
    }
    return out.toByteArray()
}

@Composable
private fun PasswordField(value: String, label: String, onChange: (String) -> Unit) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = { TextButton(onClick = { visible = !visible }) { Text(if (visible) "Ocultar" else "Ver") } },
    )
}

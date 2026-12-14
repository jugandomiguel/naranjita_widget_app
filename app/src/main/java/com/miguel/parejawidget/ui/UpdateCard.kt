package com.miguel.parejawidget.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.miguel.parejawidget.BuildConfig
import com.miguel.parejawidget.MainActivity
import com.miguel.parejawidget.update.RemoteVersion
import com.miguel.parejawidget.update.Updater
import kotlinx.coroutines.launch

/** Aviso de versión nueva, arriba de cualquier pestaña. Sin nada nuevo no ocupa sitio. */
@Composable
fun UpdateCard() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var update by remember { mutableStateOf<RemoteVersion?>(null) }
    LaunchedEffect(Unit) {
        runCatching { Updater.checkForUpdate(BuildConfig.VERSION_CODE) }.onSuccess { update = it }
    }
    val installStatus by Updater.installStatus.collectAsState()
    val updating by Updater.busy.collectAsState()
    val downloaded by Updater.downloadPercent.collectAsState()
    val handedOver by Updater.handedOver.collectAsState()
    update?.let { v ->
        // Se vuelve a leer al regresar de Ajustes; si no, el botón se queda en "Permitir".
        var canInstall by remember { mutableStateOf(ctx.packageManager.canRequestPackageInstalls()) }
        LifecycleResumeEffect(Unit) {
            canInstall = ctx.packageManager.canRequestPackageInstalls()
            onPauseOrDispose { }
        }
        Card(Modifier.fillMaxWidth().padding(start = 16.dp, top = 16.dp, end = 16.dp)) {
            Column(Modifier.padding(12.dp)) {
                Text("Nueva versión ${v.versionName}", style = MaterialTheme.typography.titleSmall)
                if (v.notes.isNotBlank()) Text(v.notes, style = MaterialTheme.typography.bodySmall)
                if (installStatus.isNotEmpty()) Text(installStatus, style = MaterialTheme.typography.bodySmall)
                downloaded?.let { ProgressLine("Descargando actualización…", it) }
                val retry = handedOver == v.versionCode
                if (retry) Text("Si sale Play Protect, acepta analizar la app.", style = MaterialTheme.typography.bodySmall)
                Button(enabled = !updating, onClick = {
                    if (!canInstall) (ctx as? MainActivity)?.openInstallPermission()
                    else scope.launch { Updater.downloadAndInstall(ctx, v) }
                }) { Text(when {
                    !canInstall -> "Permitir instalar y actualizar"
                    retry -> "Reintentar instalación"
                    else -> "Actualizar"
                }) }
            }
        }
    }
}

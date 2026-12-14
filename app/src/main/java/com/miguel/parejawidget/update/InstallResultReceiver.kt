package com.miguel.parejawidget.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.util.Log
import com.miguel.parejawidget.Notifier

/** Si Android necesita confirmación del usuario (primera vez), la deja en una notificación. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)
        val session = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        if (Updater.sessionId.let { it != null && it != session }) return
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Updater.installStatus.value = "Confirma la instalación (si no sale el diálogo, toca la notificación)"
            @Suppress("DEPRECATION")
            val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                ?: return
            confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            Updater.confirm = confirm
            try { context.startActivity(confirm) } catch (_: Exception) {}
            Notifier.confirmUpdate(context, confirm)
        } else if (status != PackageInstaller.STATUS_SUCCESS) {
            Updater.confirm = null
            val reason = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "código $status"
            Log.w("Naranjita", "Falló la instalación: $reason")
            Updater.installStatus.value =
                if (status == PackageInstaller.STATUS_FAILURE_ABORTED) "Instalación cancelada" else "No se pudo instalar: $reason"
            Notifier.cancelUpdate(context)
        }
    }
}

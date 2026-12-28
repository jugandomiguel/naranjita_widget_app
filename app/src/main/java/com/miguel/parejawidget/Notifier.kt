package com.miguel.parejawidget

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.miguel.parejawidget.data.Kind
import com.miguel.parejawidget.data.Nudge

object Notifier {
    private const val REMIND = "remind"
    private const val UPDATE = "update"
    private const val SEND = "send"
    private const val INCOMING = "incoming"

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(INCOMING, "Lo que te mandan", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(REMIND, "Recordatorios de foto", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(SEND, "Envíos", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(UPDATE, "Actualizaciones", NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun post(ctx: Context, id: Int, channel: String, title: String, text: String, pi: PendingIntent) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val n = NotificationCompat.Builder(ctx, channel).setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle(title).setContentText(text).setContentIntent(pi).setAutoCancel(true).build()
        NotificationManagerCompat.from(ctx).notify(id, n)
    }

    /** [percent] negativo = todavía no se sabe cuánto falta. */
    fun sending(ctx: Context, compressing: Boolean, percent: Int): android.app.Notification =
        NotificationCompat.Builder(ctx, SEND).setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("Enviando video 🎥")
            .setContentText(if (percent < 0) "Preparando…" else "${if (compressing) "Comprimiendo" else "Subiendo"} $percent %")
            .setProgress(100, maxOf(percent, 0), percent < 0).setOngoing(true).setOnlyAlertOnce(true).build()

    fun syncing(ctx: Context): android.app.Notification =
        NotificationCompat.Builder(ctx, SEND).setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Recogiendo lo nuevo").setOngoing(true).build()

    fun received(ctx: Context, kind: Kind, partner: String) {
        val what = when (kind) { Kind.PHOTO -> "una foto 💌"; Kind.VIDEO -> "un video 🎥"; Kind.DRAWING -> "un dibujo 🎨" }
        val open = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        post(ctx, 4, INCOMING, "${partner.ifBlank { "Tu pareja" }} te mandó $what", "Toca para verlo",
            PendingIntent.getActivity(ctx, 4, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    }

    fun nudge(ctx: Context, partner: String, kind: Nudge) {
        val open = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        post(ctx, 5, INCOMING, "${partner.ifBlank { "Tu pareja" }} ${kind.notice} ${kind.emoji}", "Toca para abrir Naranjita",
            PendingIntent.getActivity(ctx, 5, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    }

    /** Pedidos de recuperar fotos y cómo acabaron. */
    fun restore(ctx: Context, title: String, text: String) {
        val open = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        post(ctx, 7, INCOMING, title, text,
            PendingIntent.getActivity(ctx, 7, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    }

    fun remind(ctx: Context) {
        val i = Intent(ctx, MainActivity::class.java).putExtra("shoot", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        post(ctx, 1, REMIND, "💌 ¡Mándale una foto!", "Toca para tomarla y enviarla", PendingIntent.getActivity(ctx, 1, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    }

    fun cancelUpdate(ctx: Context) = NotificationManagerCompat.from(ctx).cancel(2)

    /** Android pide confirmar la instalación (p. ej. la primera vez): se deja como notificación. */
    fun confirmUpdate(ctx: Context, confirm: Intent) =
        post(ctx, 2, UPDATE, "Actualización lista", "Toca para instalarla",
            PendingIntent.getActivity(ctx, 2, confirm, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
}

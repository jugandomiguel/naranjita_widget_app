package com.miguel.parejawidget.work

import android.content.Context
import android.content.pm.ServiceInfo
import android.util.Log
import androidx.work.*
import com.miguel.parejawidget.BuildConfig
import com.miguel.parejawidget.Notifier
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.data.Cloud
import com.miguel.parejawidget.data.Kind
import com.miguel.parejawidget.data.LocalFiles
import com.miguel.parejawidget.data.PartnerRestore
import com.miguel.parejawidget.data.Videos
import com.miguel.parejawidget.data.inHours
import com.miguel.parejawidget.update.Updater
import com.miguel.parejawidget.widget.refreshWidgets
import java.io.File
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.cancellation.CancellationException
import java.util.Calendar
import java.util.UUID
import java.util.concurrent.TimeUnit

private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
private val unmetered = Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()
private const val FORCE = "force"

/** Cada ~15 min: trae fotos y dibujos nuevos, refresca widgets y (si está permitido) se actualiza sola. */
class SyncWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    /** Antes de Android 12 un trabajo urgente corre en primer plano y necesita su notificación. */
    override suspend fun getForegroundInfo() = ForegroundInfo(
        6, Notifier.syncing(applicationContext), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

    override suspend fun doWork(): Result {
        val s = Store(applicationContext)
        if (!s.paired) return Result.success()
        // Sin esperar respuesta del servidor no sigue: aparte y con límite, para no frenar la descarga.
        runCatching { withTimeout(10_000) { Cloud.registerPush(applicationContext) } }
        return try {
            Cloud.fetchNewPhotos(applicationContext, inputData.getBoolean(FORCE, false))
            // Aparte: si falla (p. ej. reglas sin publicar) no debe frenar lo demás.
            runCatching { Cloud.syncProfiles(applicationContext) }
            runCatching { PartnerRestore.sync(applicationContext) }
                .onFailure { Log.w("Naranjita", "No se pudo revisar la recuperación", it) }
            refreshWidgets(applicationContext)
            autoUpdate(s)
            Result.success()
        } catch (e: Exception) { Result.retry() }
    }

    private suspend fun autoUpdate(s: Store) {
        val now = System.currentTimeMillis()
        if (now - s.lastUpdateCheck < TimeUnit.HOURS.toMillis(12)) return
        s.lastUpdateCheck = now
        if (!applicationContext.packageManager.canRequestPackageInstalls()) return
        runCatching { Updater.checkForUpdate(BuildConfig.VERSION_CODE)?.let { Updater.downloadAndInstall(applicationContext, it) } }
    }
}

class SendWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    private var shown: Pair<Boolean, Int>? = null

    /** Publica el avance para la barra de la pestaña Foto y, si es video, la de la notificación. */
    private suspend fun report(video: Boolean, compressing: Boolean, percent: Int) {
        if (shown == compressing to percent) return
        shown = compressing to percent
        setProgress(workDataOf(PROGRESS_COMPRESSING to compressing, PROGRESS_PERCENT to percent))
        if (video) runCatching { setForeground(foreground(compressing, percent)) }
    }

    override suspend fun doWork(): Result {
        val input = File(inputData.getString("path") ?: return Result.failure())
        val id = inputData.getString("id") ?: return Result.failure()
        // El outbox dice qué es por la extensión: .jpg foto, .draw dibujo, .video/.mp4 video.
        val kind = when (input.extension) { "jpg" -> Kind.PHOTO; "draw" -> Kind.DRAWING; else -> Kind.VIDEO }
        val video = kind == Kind.VIDEO
        val s = Store(applicationContext)
        return try {
            // Sin primer plano Android corta los trabajos largos; si no lo permite ahora, se intenta igual.
            if (video) runCatching { setForeground(foreground(true, -1)) }
            val file = if (video) prepareVideo(s, input.parentFile!!, id) else input
            if (file == null || !file.exists()) return Result.success()
            Cloud.send(applicationContext, file, id, kind) { report(video, false, it) }
            s.lastDeliveredTs = System.currentTimeMillis()
            file.delete(); s.forgetSend(id); Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Naranjita", "Falló el envío (intento ${runAttemptCount + 1})", e)
            if (runAttemptCount < 8) Result.retry() else Result.failure()
        }
    }

    /** Comprime una sola vez: los reintentos reutilizan el mismo MP4 para reanudar la subida. */
    private suspend fun prepareVideo(s: Store, dir: File, id: String): File? {
        val source = File(dir, "$id.video")
        val out = File(dir, "$id.mp4")
        if (!out.exists()) {
            if (!source.exists()) return null
            val tmp = File(dir, "$id.tmp")
            tmp.delete()
            Videos.compress(applicationContext, source, tmp) { report(true, true, it) }
            check(tmp.renameTo(out)) { "no se pudo guardar el video comprimido" }
            s.setUploaded(id, 0)
        }
        source.delete()
        val ts = s.copyTs(id)
        if (ts > 0 && runCatching { LocalFiles.saveToGallery(applicationContext, out, "naranjita_enviada_$ts.mp4", true) }.isSuccess) {
            s.setCopyTs(id, 0)
        }
        return out
    }

    private fun foreground(compressing: Boolean, percent: Int) = ForegroundInfo(
        3, Notifier.sending(applicationContext, compressing, percent), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

    companion object {
        const val PROGRESS_COMPRESSING = "compressing"
        const val PROGRESS_PERCENT = "percent"
    }
}

/** Manda a la pareja lo que aceptó recuperar. Si Android lo corta, sigue por donde iba. */
class RestoreSendWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result = try {
        PartnerRestore.sendBatch(applicationContext); Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("Naranjita", "Falló el envío de lo recuperado", e)
        if (runAttemptCount < 8) Result.retry() else Result.failure()
    }
}

class ReminderWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val s = Store(applicationContext)
        if (s.paired && inHours(hour, s.remindFrom, s.remindTo)) Notifier.remind(applicationContext)
        return Result.success()
    }
}

object Scheduler {
    fun start(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        wm.enqueueUniquePeriodicWork("sync", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).setConstraints(online).build())
        applyReminders(ctx)
    }

    fun applyReminders(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        val h = Store(ctx).reminderHours
        if (h <= 0) wm.cancelUniqueWork("remind")
        else wm.enqueueUniquePeriodicWork("remind", ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<ReminderWorker>(h.toLong(), TimeUnit.HOURS).build())
    }

    fun syncNow(ctx: Context) = WorkManager.getInstance(ctx).enqueueUniqueWork("sync-now", ExistingWorkPolicy.REPLACE,
        OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(online).build())

    /** El botón de Ajustes: con nombre propio, para que un aviso que llegue no lo cancele. Devuelve su id para seguirlo. */
    fun syncManual(ctx: Context): UUID {
        val work = OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(online).build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("sync-manual", ExistingWorkPolicy.REPLACE, work)
        return work.id
    }

    /** Llegó un aviso: recoger ya. Si hay otra recogida en marcha, va detrás sin cortarla. */
    fun pushSync(ctx: Context) = WorkManager.getInstance(ctx).enqueueUniqueWork("sync-push", ExistingWorkPolicy.APPEND_OR_REPLACE,
        OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(online)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST).build())

    /** «Descargar ya»: baja lo que esperaba Wi‑Fi, con la red que haya. */
    fun downloadNow(ctx: Context) = WorkManager.getInstance(ctx).enqueueUniqueWork("download-now", ExistingWorkPolicy.KEEP,
        OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(online).setInputData(workDataOf(FORCE to true)).build())

    fun syncOnWifi(ctx: Context) = WorkManager.getInstance(ctx).enqueueUniqueWork("sync-wifi", ExistingWorkPolicy.KEEP,
        OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(unmetered).build())

    fun restoreSend(ctx: Context) = WorkManager.getInstance(ctx).enqueueUniqueWork("restore-send", ExistingWorkPolicy.KEEP,
        OneTimeWorkRequestBuilder<RestoreSendWorker>().setConstraints(unmetered)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build())
    suspend fun cancelRestoreSend(ctx: Context) { WorkManager.getInstance(ctx).cancelUniqueWork("restore-send").await() }

    const val SEND_TAG = "send"

    /** [force] = usar la red que haya aunque el ajuste pida Wi‑Fi. */
    fun send(
        ctx: Context, photoId: String, path: String,
        policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP, force: Boolean = false,
        /** Cuándo se le dio a enviar; los reintentos no lo pasan y conservan el guardado. */
        at: Long = 0,
    ) {
        if (at > 0) Store(ctx).setSentAt(photoId, at)
        val video = File(path).extension in listOf("video", "mp4")
        val wifi = !force && Store(ctx).wifiOnly(video, upload = true)
        WorkManager.getInstance(ctx).enqueueUniqueWork(
            "send-$photoId", policy,
            OneTimeWorkRequestBuilder<SendWorker>().setConstraints(if (wifi) unmetered else online).addTag(SEND_TAG)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .setInputData(workDataOf("id" to photoId, "path" to path)).build())
    }

    /** Vuelve a programar todo lo que sigue en el outbox: al reintentar o al cambiar los ajustes de red. */
    fun resendPending(ctx: Context, force: Boolean = false) =
        LocalFiles.outbox(ctx).listFiles().orEmpty().filter { it.extension != "tmp" }.distinctBy { it.nameWithoutExtension }
            .forEach { send(ctx, it.nameWithoutExtension, it.path, ExistingWorkPolicy.REPLACE, force) }
}

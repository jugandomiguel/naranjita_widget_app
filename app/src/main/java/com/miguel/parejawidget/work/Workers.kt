package com.miguel.parejawidget.work

import android.content.Context
import android.content.pm.ServiceInfo
import android.util.Log
import androidx.glance.appwidget.updateAll
import androidx.work.*
import com.miguel.parejawidget.BuildConfig
import com.miguel.parejawidget.Notifier
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.data.Cloud
import com.miguel.parejawidget.data.LocalFiles
import com.miguel.parejawidget.data.Videos
import com.miguel.parejawidget.update.Updater
import com.miguel.parejawidget.widget.NotesWidget
import com.miguel.parejawidget.widget.PhotoWidget
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import java.util.Calendar
import java.util.concurrent.TimeUnit

private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

/** Cada ~15 min: trae fotos y notas nuevas, refresca widgets y (si está permitido) se actualiza sola. */
class SyncWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val s = Store(applicationContext)
        if (!s.paired) return Result.success()
        return try {
            Cloud.fetchNewPhotos(applicationContext)
            Cloud.syncNotes(applicationContext)
            // Aparte: si falla (p. ej. reglas sin publicar) no debe frenar lo demás.
            runCatching { Cloud.syncProfiles(applicationContext) }
            PhotoWidget().updateAll(applicationContext)
            NotesWidget().updateAll(applicationContext)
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
    override suspend fun doWork(): Result {
        val input = File(inputData.getString("path") ?: return Result.failure())
        val id = inputData.getString("id") ?: return Result.failure()
        val video = input.extension != "jpg"
        val s = Store(applicationContext)
        return try {
            // Sin primer plano Android corta los trabajos largos; si no lo permite ahora, se intenta igual.
            if (video) runCatching { setForeground(foreground()) }
            val file = if (video) prepareVideo(s, input.parentFile!!, id) else input
            if (file == null || !file.exists()) return Result.success()
            Cloud.send(applicationContext, file, id, video)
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
            Videos.compress(applicationContext, source, tmp)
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

    private fun foreground() =
        ForegroundInfo(3, Notifier.sending(applicationContext), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
}

class ReminderWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (Store(applicationContext).paired && hour in 9..21) Notifier.remind(applicationContext)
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

    const val SEND_TAG = "send"

    fun send(ctx: Context, photoId: String, path: String, policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP) = WorkManager.getInstance(ctx).enqueueUniqueWork(
        "send-$photoId", policy,
        OneTimeWorkRequestBuilder<SendWorker>().setConstraints(online).addTag(SEND_TAG)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .setInputData(workDataOf("id" to photoId, "path" to path)).build())
}

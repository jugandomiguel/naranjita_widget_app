package com.miguel.parejawidget.work

import android.content.Context
import android.util.Log
import androidx.glance.appwidget.updateAll
import androidx.work.*
import com.miguel.parejawidget.BuildConfig
import com.miguel.parejawidget.Notifier
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.data.Cloud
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
        val file = File(inputData.getString("path") ?: return Result.failure())
        val id = inputData.getString("id") ?: return Result.failure()
        if (!file.exists()) return Result.success()
        return try {
            Cloud.sendPhoto(applicationContext, file, id)
            Store(applicationContext).lastDeliveredTs = System.currentTimeMillis()
            file.delete(); Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Naranjita", "Falló el envío de la foto (intento ${runAttemptCount + 1})", e)
            if (runAttemptCount < 8) Result.retry() else Result.failure()
        }
    }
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

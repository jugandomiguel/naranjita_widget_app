package com.miguel.parejawidget

import android.app.Application
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings
import com.miguel.parejawidget.data.Vault
import com.miguel.parejawidget.update.Updater
import com.miguel.parejawidget.work.Scheduler
import kotlin.concurrent.thread

class ParejaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Caché local pequeña: guarda las notas offline pero no acumula los trozos de fotos.
        FirebaseFirestore.getInstance().firestoreSettings = FirebaseFirestoreSettings.Builder()
            .setLocalCacheSettings(PersistentCacheSettings.newBuilder().setSizeBytes(20L * 1024 * 1024).build()).build()
        Store(this).rememberLegacyTag()
        Notifier.ensureChannels(this)
        Scheduler.start(this)
        Updater.deleteOldApks(cacheDir, BuildConfig.VERSION_CODE)
        // Lo que se guardó antes de haber copia interna; aparte para no retrasar la apertura.
        thread(priority = Thread.MIN_PRIORITY) { runCatching { Vault.backfill(this) } }
    }
}

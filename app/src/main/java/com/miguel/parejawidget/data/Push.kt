package com.miguel.parejawidget.data

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.miguel.parejawidget.BuildConfig
import com.miguel.parejawidget.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Pide al servidor de avisos (push/) que despierte el otro teléfono. No lleva contenido. */
object Push {
    /** Si falla no pasa nada: el otro teléfono lo recoge en su revisión periódica. */
    suspend fun notifyPartner(s: Store) {
        if (BuildConfig.PUSH_URL.isEmpty() || !s.paired) return
        val couple = s.coupleId ?: return
        runCatching {
            val token = FirebaseAuth.getInstance().currentUser!!.getIdToken(false).await().token!!
            withContext(Dispatchers.IO) {
                val c = URL(BuildConfig.PUSH_URL).openConnection() as HttpURLConnection
                try {
                    c.connectTimeout = 10_000; c.readTimeout = 10_000
                    c.requestMethod = "POST"; c.doOutput = true
                    c.setRequestProperty("Authorization", "Bearer $token")
                    c.setRequestProperty("Content-Type", "application/json")
                    val body = JSONObject().put("coupleId", couple).put("deviceId", s.deviceId)
                    c.outputStream.use { it.write(body.toString().toByteArray()) }
                    check(c.responseCode == 200) { "el servidor respondió ${c.responseCode}" }
                } finally {
                    c.disconnect()
                }
            }
        }.onFailure { Log.w("Naranjita", "No se pudo avisar a la pareja", it) }
    }
}

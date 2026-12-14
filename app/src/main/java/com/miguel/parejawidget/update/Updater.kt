package com.miguel.parejawidget.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import com.miguel.parejawidget.BuildConfig
import com.miguel.parejawidget.Notifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Datos de una versión publicada en GitHub Releases (leídos de `version.json`). */
data class RemoteVersion(
    val versionCode: Int,
    val versionName: String,
    val notes: String,
    val sha256: String,
    val apkUrl: String,
)

object Updater {
    /** Lo que pasa después de entregar el APK al instalador; lo actualiza [InstallResultReceiver]. */
    val installStatus = MutableStateFlow("")
    /** Solo mientras descarga y entrega el APK: si se cierra el aviso del instalador, Android puede no decir nada. */
    val busy = MutableStateFlow(false)
    /** Versión ya entregada al instalador; si la app sigue abierta, el botón ofrece reintentar. */
    val handedOver = MutableStateFlow<Int?>(null)
    /** Sesión vigente; los resultados de las descartadas se ignoran. null si el proceso es nuevo. */
    @Volatile var sessionId: Int? = null
        private set
    /** La confirmación que Android pidió para esa sesión; null cuando ya hay resultado. */
    @Volatile var confirm: Intent? = null
    /** Porcentaje descargado; -1 si no se conoce el tamaño; null si no hay descarga. */
    val downloadPercent = MutableStateFlow<Int?>(null)

    private fun get(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 30_000
            setRequestProperty("Accept", "application/vnd.github+json")
        }

    /** Devuelve la versión remota si es más nueva que la instalada; null si no hay nada nuevo. */
    suspend fun checkForUpdate(installedCode: Int): RemoteVersion? = withContext(Dispatchers.IO) {
        // El APK publicado es el de la app normal: la de pruebas no debe instalarlo.
        if (BuildConfig.TEST_APP) return@withContext null
        val release = JSONObject(get("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest").inputStream.bufferedReader().readText())
        val assets = release.getJSONArray("assets")
        fun assetUrl(name: String): String? =
            (0 until assets.length()).map { assets.getJSONObject(it) }
                .firstOrNull { it.getString("name") == name }?.getString("browser_download_url")
        val metaUrl = assetUrl("version.json") ?: return@withContext null
        val apkUrl = assetUrl("app-release.apk") ?: return@withContext null
        val meta = JSONObject(get(metaUrl).inputStream.bufferedReader().readText())
        val remote = RemoteVersion(
            versionCode = meta.getInt("versionCode"),
            versionName = meta.getString("versionName"),
            notes = meta.optString("notes"),
            sha256 = meta.getString("sha256"),
            apkUrl = apkUrl,
        )
        remote.takeIf { it.versionCode > installedCode }
    }

    /** Descarga el APK, comprueba el SHA-256 y lo entrega a PackageInstaller. Si ya hay uno en marcha no hace nada. */
    suspend fun downloadAndInstall(context: Context, v: RemoteVersion) = withContext(Dispatchers.IO) {
        if (!busy.compareAndSet(expect = false, update = true)) return@withContext
        installStatus.value = ""
        try {
            install(context, v)
        } catch (e: Exception) {
            installStatus.value = "No se pudo actualizar: ${e.message}"
        } finally {
            busy.value = false
            downloadPercent.value = null
        }
    }

    private fun download(url: String, target: File) {
        downloadPercent.value = -1
        val connection = get(url)
        val total = connection.contentLengthLong
        var read = 0L
        connection.inputStream.use { i ->
            target.outputStream().use { o ->
                val buffer = ByteArray(65536)
                while (true) {
                    val n = i.read(buffer); if (n < 0) break
                    o.write(buffer, 0, n); read += n
                    if (total > 0) downloadPercent.value = (read * 100 / total).toInt()
                }
            }
        }
    }

    private fun install(context: Context, v: RemoteVersion) {
        val installer = context.packageManager.packageInstaller
        // Si el intento sigue vivo se reabre su aviso: uno nuevo quedaría detrás del anterior.
        val pending = confirm
        if (pending != null && handedOver.value == v.versionCode && sessionId?.let(installer::getSessionInfo) != null) {
            context.startActivity(pending)
            return
        }

        val apk = File(context.cacheDir, "update-${v.versionCode}.apk")
        // Al reintentar sirve el que ya se descargó.
        if (!apk.matches(v.sha256)) {
            download(v.apkUrl, apk)
            downloadPercent.value = null
            check(apk.matches(v.sha256)) { "El APK descargado no coincide con el hash publicado" }
        }

        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            // Android 12+: si la app es el instalador original, actualiza sin pedir confirmación.
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        sessionId = id
        confirm = null
        // Fuera los intentos anteriores que se quedaron a medias.
        installer.mySessions.filter { it.sessionId != id }
            .forEach { runCatching { installer.abandonSession(it.sessionId) } }
        Notifier.cancelUpdate(context)
        installer.openSession(id).use { s ->
            apk.inputStream().use { i -> s.openWrite("app.apk", 0, apk.length()).use { o -> i.copyTo(o); s.fsync(o) } }
            val pi = PendingIntent.getBroadcast(
                context, id, Intent(context, InstallResultReceiver::class.java).setPackage(context.packageName),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            s.commit(pi.intentSender)
        }
        handedOver.value = v.versionCode
    }

    private fun File.matches(sha256: String): Boolean {
        if (!isFile) return false
        val digest = MessageDigest.getInstance("SHA-256")
        inputStream().use { i -> val b = ByteArray(65536); while (true) { val n = i.read(b); if (n < 0) break; digest.update(b, 0, n) } }
        return digest.digest().joinToString("") { "%02x".format(it) }.equals(sha256, ignoreCase = true)
    }

    /** Borra los APK de la versión instalada y anteriores; uno más nuevo puede estar descargándose o por reintentar. */
    fun deleteOldApks(dir: File, installedCode: Int) {
        dir.listFiles().orEmpty().forEach {
            val code = Regex("""update-(\d+)\.apk""").matchEntire(it.name)?.groupValues?.get(1)?.toIntOrNull()
            if (code != null && code <= installedCode) it.delete()
        }
    }
}

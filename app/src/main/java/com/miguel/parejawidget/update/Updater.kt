package com.miguel.parejawidget.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import com.miguel.parejawidget.BuildConfig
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

    private fun get(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 30_000
            setRequestProperty("Accept", "application/vnd.github+json")
        }

    /** Devuelve la versión remota si es más nueva que la instalada; null si no hay nada nuevo. */
    suspend fun checkForUpdate(installedCode: Int): RemoteVersion? = withContext(Dispatchers.IO) {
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

    /** Descarga el APK, comprueba el SHA-256 y lo entrega a PackageInstaller. */
    suspend fun downloadAndInstall(context: Context, v: RemoteVersion) = withContext(Dispatchers.IO) {
        val apk = File(context.cacheDir, "update-${v.versionCode}.apk")
        get(v.apkUrl).inputStream.use { i -> apk.outputStream().use { o -> i.copyTo(o) } }
        val digest = MessageDigest.getInstance("SHA-256")
        apk.inputStream().use { i -> val b = ByteArray(65536); while (true) { val n = i.read(b); if (n < 0) break; digest.update(b, 0, n) } }
        val hex = digest.digest().joinToString("") { "%02x".format(it) }
        check(hex.equals(v.sha256, ignoreCase = true)) { "El APK descargado no coincide con el hash publicado" }

        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            // Android 12+: si la app es el instalador original, actualiza sin pedir confirmación.
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { s ->
            apk.inputStream().use { i -> s.openWrite("app.apk", 0, apk.length()).use { o -> i.copyTo(o); s.fsync(o) } }
            val pi = PendingIntent.getBroadcast(
                context, id, Intent(context, InstallResultReceiver::class.java).setPackage(context.packageName),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            s.commit(pi.intentSender)
        }
    }
}

package com.miguel.parejawidget

import android.content.Context
import com.miguel.parejawidget.crypto.KeyWrap
import com.miguel.parejawidget.crypto.PairingCode
import com.miguel.parejawidget.data.Backup
import com.miguel.parejawidget.data.Profile
import com.miguel.parejawidget.data.coupleTag
import java.util.Base64
import java.util.UUID

/** Ajustes locales: pareja, clave de cifrado y estado de sincronización. */
class Store(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("pw", Context.MODE_PRIVATE)

    val coupleId: String? get() = p.getString("couple", null)
    /** Clave de pareja. En disco solo queda envuelta con el Keystore. */
    val key: ByteArray?
        get() = synchronized(Store) {
            p.getString("key", null)?.let { return migrate(Base64.getDecoder().decode(it)) }
            val wrapped = p.getString("wkey", null) ?: return null
            runCatching { KeyWrap.unwrap(Base64.getDecoder().decode(wrapped)) }.getOrNull()
        }

    /** Versiones anteriores guardaban la clave sin envolver. Si el Keystore falla, se reintenta luego. */
    private fun migrate(plain: ByteArray): ByteArray {
        runCatching { saveWrapped(plain).remove("key").apply() }
        return plain
    }

    private fun saveWrapped(key: ByteArray) =
        p.edit().putString("wkey", Base64.getEncoder().encodeToString(KeyWrap.wrap(key)))
    val paired: Boolean get() = coupleId != null && key != null

    val deviceId: String
        get() = p.getString("device", null) ?: UUID.randomUUID().toString().also { p.edit().putString("device", it).apply() }

    fun pair(coupleId: String, key: ByteArray) = synchronized(Store) {
        saveWrapped(key).putString("couple", coupleId).remove("key").apply()
    }

    /** Lo que va en la copia del emparejamiento; `null` si no hay pareja. */
    fun backup(avatar: ByteArray?): Backup? {
        return Backup(coupleId ?: return null, key ?: return null, deviceId, me, partner, partnerName, avatar)
    }

    /** Lo que ya se había publicado sigue arriba, así que no queda nada pendiente de subir. */
    fun restore(b: Backup) = synchronized(Store) {
        saveWrapped(b.key).putString("couple", b.coupleId).putString("device", b.deviceId)
            .putString("me", b.me.toJson()).putString("partner", b.partner.toJson())
            .putString("partnerName", b.partnerName).putBoolean("avatarUp", true).remove("key").apply()
    }

    /** La foto, el nombre y el cumpleaños propios se conservan y quedan pendientes de subir a la pareja siguiente. */
    fun unpair() = synchronized(Store) {
        p.edit().remove("couple").remove("key").remove("wkey").remove("done").remove("partner").remove("seenNudge")
            .remove("restoreAt").remove("restoreGot").remove("restoreFailed").remove("restoreResult")
            .putString("me", me.alone().toJson()).putBoolean("avatarUp", false).apply()
    }

    val partnerTag: String? get() = coupleId?.let(::coupleTag)
    /** La pareja que había al empezar a marcar lo recibido; "" si no había ninguna. */
    val legacyTag: String get() = p.getString("legacyTag", "")!!
    fun rememberLegacyTag() {
        if (!p.contains("legacyTag")) p.edit().putString("legacyTag", partnerTag.orEmpty()).apply()
    }

    fun qrText(): String? = if (paired) PairingCode.encode(coupleId!!, key!!) else null

    fun isProcessed(id: String) = p.getStringSet("done", emptySet())!!.contains(id)
    fun markProcessed(id: String) {
        val s = p.getStringSet("done", emptySet())!!.toMutableList().apply { add(id) }.takeLast(200).toSet()
        p.edit().putStringSet("done", s).apply()
    }

    /** Al enviar una foto retocada, guardar también la de antes de retocarla. */
    var keepOriginalPhoto: Boolean
        get() = p.getBoolean("keepOriginalPhoto", false)
        set(v) = p.edit().putBoolean("keepOriginalPhoto", v).apply()
    var keepOriginalVideo: Boolean
        get() = p.getBoolean("keepOriginal", true)
        set(v) = p.edit().putBoolean("keepOriginal", v).apply()
    /** Trozos ya subidos de un envío, para reanudarlo. */
    fun uploaded(id: String) = p.getInt("up:$id", 0)
    fun setUploaded(id: String, n: Int) = p.edit().putInt("up:$id", n).apply()
    /** Momento del envío de un video cuya copia comprimida hay que guardar en la galería (0 = no). */
    fun copyTs(id: String) = p.getLong("copy:$id", 0)
    fun setCopyTs(id: String, ts: Long) = p.edit().putLong("copy:$id", ts).apply()
    /** Cuándo se le dio a enviar: es la hora que ven los dos, aunque suba más tarde (0 = no se sabe). */
    fun sentAt(id: String) = p.getLong("at:$id", 0)
    fun setSentAt(id: String, ts: Long) = p.edit().putLong("at:$id", ts).apply()
    fun forgetSend(id: String) = p.edit().remove("up:$id").remove("copy:$id").remove("at:$id").apply()
    /** Si la foto y los datos propios de «Nosotros» ya subieron (la clave guardada es la de antes). */
    var profileUploaded: Boolean
        get() = p.getBoolean("avatarUp", true)
        set(v) = p.edit().putBoolean("avatarUp", v).apply()
    /** Última dirección de avisos registrada, con su pareja. */
    var pushRegistered: String
        get() = p.getString("push", "")!!
        set(v) = p.edit().putString("push", v).apply()
    var reminderHours: Int
        get() = p.getInt("remind", 6)
        set(v) = p.edit().putInt("remind", v).apply()
    var lastUpdateCheck: Long
        get() = p.getLong("upd", 0)
        set(v) = p.edit().putLong("upd", v).apply()
    /** Última vez que una foto terminó de subirse. */
    var lastDeliveredTs: Long
        get() = p.getLong("delivered", 0)
        set(v) = p.edit().putLong("delivered", v).apply()
    var lastSentTs: Long
        get() = p.getLong("sent", 0)
        set(v) = p.edit().putLong("sent", v).apply()

    /** "system", "light" o "dark". */
    var theme: String
        get() = p.getString("theme", "system")!!
        set(v) = p.edit().putString("theme", v).apply()

    private fun wifiKey(video: Boolean, upload: Boolean) =
        "wifi:${if (upload) "up" else "down"}:${if (video) "video" else "photo"}"
    /** Si las fotos y dibujos, o los videos, solo suben o bajan con una red sin límite de datos. */
    fun wifiOnly(video: Boolean, upload: Boolean) = p.getBoolean(wifiKey(video, upload), false)
    fun setWifiOnly(video: Boolean, upload: Boolean, v: Boolean) = p.edit().putBoolean(wifiKey(video, upload), v).apply()

    var notifyIncoming: Boolean
        get() = p.getBoolean("notifyIn", true)
        set(v) = p.edit().putBoolean("notifyIn", v).apply()
    /** Fichas de las que ya se avisó (una puede quedarse esperando Wi‑Fi y volver a procesarse). */
    fun wasNotified(id: String) = p.getStringSet("told", emptySet())!!.contains(id)
    fun markNotified(id: String) {
        val s = p.getStringSet("told", emptySet())!!.toMutableList().apply { add(id) }.takeLast(200).toSet()
        p.edit().putStringSet("told", s).apply()
    }

    /** Últimos colores usados al dibujar, el más reciente primero. */
    var recentColors: List<Int>
        get() = p.getString("colors", "")!!.split(',').mapNotNull { it.toIntOrNull() }
        set(v) = p.edit().putString("colors", v.joinToString(",")).apply()

    var remindFrom: Int
        get() = p.getInt("remindFrom", 9)
        set(v) = p.edit().putInt("remindFrom", v).apply()
    var remindTo: Int
        get() = p.getInt("remindTo", 21)
        set(v) = p.edit().putInt("remindTo", v).apply()

    /** Cómo llamas a tu pareja en este teléfono; vacío = «tu pareja». */
    var partnerName: String
        get() = p.getString("partnerName", "")!!
        set(v) = p.edit().putString("partnerName", v).apply()

    val me: Profile get() = Profile.fromJson(p.getString("me", "")!!)
    var partner: Profile
        get() = Profile.fromJson(p.getString("partner", "")!!)
        private set(v) = p.edit().putString("partner", v.toJson()).apply()

    /** Un cambio hecho aquí: queda pendiente de publicar. */
    fun editMe(change: (Profile) -> Profile) = synchronized(Store) {
        p.edit().putString("me", change(me).toJson()).putBoolean("avatarUp", false).apply()
    }

    /** Lo que publicó la pareja; de ahí se toma también lo compartido que sea más nuevo. */
    fun receivePartner(profile: Profile) = synchronized(Store) {
        partner = profile
        p.edit().putString("me", me.adopt(profile).toJson()).apply()
    }

    /** El apodo puesto aquí o, si no hay, el nombre que se puso la pareja. */
    val partnerDisplay: String get() = partnerName.ifBlank { partner.name }

    /** El último «Pienso en ti» del que ya se avisó. */
    var seenNudge: Long
        get() = p.getLong("seenNudge", 0)
        set(v) = p.edit().putLong("seenNudge", v).apply()

    /** El pedido propio de recuperación en marcha (0 = ninguno), lo que ya llegó y cómo acabó el último. */
    val restoreAt: Long get() = p.getLong("restoreAt", 0)
    val restoreGot: Int get() = p.getInt("restoreGot", 0)
    val restoreFailed: Int get() = p.getInt("restoreFailed", 0)
    val restoreResult: String get() = p.getString("restoreResult", "")!!
    fun startRestore(at: Long) =
        p.edit().putLong("restoreAt", at).remove("restoreGot").remove("restoreFailed").remove("restoreResult").apply()
    fun countRestored(ok: Boolean) =
        if (ok) p.edit().putInt("restoreGot", restoreGot + 1).apply() else p.edit().putInt("restoreFailed", restoreFailed + 1).apply()
    fun endRestore(result: String) = p.edit().remove("restoreAt").putString("restoreResult", result).apply()
    /** Trozos subidos ese día para que la pareja recupere lo suyo. */
    fun restoreChunks(day: String): Int = if (p.getString("restoreDay", "") == day) p.getInt("restoreChunks", 0) else 0
    fun countRestoreChunk(day: String) =
        p.edit().putInt("restoreChunks", restoreChunks(day) + 1).putString("restoreDay", day).apply()

    private companion object
}

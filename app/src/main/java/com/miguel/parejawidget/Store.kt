package com.miguel.parejawidget

import android.content.Context
import com.miguel.parejawidget.crypto.KeyWrap
import com.miguel.parejawidget.crypto.PairingCode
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

    fun unpair() = synchronized(Store) { p.edit().remove("couple").remove("key").remove("wkey").remove("done").apply() }

    fun qrText(): String? = if (paired) PairingCode.encode(coupleId!!, key!!) else null

    fun isProcessed(id: String) = p.getStringSet("done", emptySet())!!.contains(id)
    fun markProcessed(id: String) {
        val s = p.getStringSet("done", emptySet())!!.toMutableList().apply { add(id) }.takeLast(200).toSet()
        p.edit().putStringSet("done", s).apply()
    }

    var avatarUploaded: Boolean
        get() = p.getBoolean("avatarUp", true)
        set(v) = p.edit().putBoolean("avatarUp", v).apply()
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

    private companion object
}

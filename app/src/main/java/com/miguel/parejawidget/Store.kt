package com.miguel.parejawidget

import android.content.Context
import com.miguel.parejawidget.crypto.PairingCode
import java.util.Base64
import java.util.UUID

/** Ajustes locales: pareja, clave de cifrado y estado de sincronización. */
class Store(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("pw", Context.MODE_PRIVATE)

    val coupleId: String? get() = p.getString("couple", null)
    val key: ByteArray? get() = p.getString("key", null)?.let { Base64.getDecoder().decode(it) }
    val paired: Boolean get() = coupleId != null && key != null

    val deviceId: String
        get() = p.getString("device", null) ?: UUID.randomUUID().toString().also { p.edit().putString("device", it).apply() }

    fun pair(coupleId: String, key: ByteArray) =
        p.edit().putString("couple", coupleId).putString("key", Base64.getEncoder().encodeToString(key)).apply()

    fun unpair() = p.edit().remove("couple").remove("key").remove("done").apply()

    fun qrText(): String? = if (paired) PairingCode.encode(coupleId!!, key!!) else null

    fun isProcessed(id: String) = p.getStringSet("done", emptySet())!!.contains(id)
    fun markProcessed(id: String) {
        val s = p.getStringSet("done", emptySet())!!.toMutableList().apply { add(id) }.takeLast(200).toSet()
        p.edit().putStringSet("done", s).apply()
    }

    var reminderHours: Int
        get() = p.getInt("remind", 6)
        set(v) = p.edit().putInt("remind", v).apply()
    var lastUpdateCheck: Long
        get() = p.getLong("upd", 0)
        set(v) = p.edit().putLong("upd", v).apply()
    var lastSentTs: Long
        get() = p.getLong("sent", 0)
        set(v) = p.edit().putLong("sent", v).apply()
}

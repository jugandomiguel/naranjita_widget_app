package com.miguel.parejawidget.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Algo que agregan los dos en «Nosotros»: una fecha de una sola vez ([PLAN]) o que vuelve cada año ([DATE]).
 * Borrar deja la marca [deleted], para que no reaparezca con la copia del otro teléfono.
 */
data class Item(
    val id: String,
    val kind: String,
    val title: String = "",
    /** `aaaa-mm-dd`. */
    val date: String = "",
    val icon: String = "",
    val deleted: Boolean = false,
    /** Hora del último cambio: entre dos copias vale la más nueva. */
    val at: Long = 0,
) {
    fun removed(now: Long) = Item(id, kind, deleted = true, at = now)

    companion object {
        const val PLAN = "plan"
        const val DATE = "date"
        /** Cuántas puede haber a la vista: el perfil entero va en un documento de Firestore. */
        const val MAX = 50
    }
}

/** Une dos copias por id. En un empate gana [mine]. */
fun mergeItems(mine: List<Item>, theirs: List<Item>): List<Item> =
    (mine + theirs).groupBy { it.id }.values.map { copies -> copies.maxBy { it.at } }

fun itemsToJson(items: List<Item>) = JSONArray(items.map {
    JSONObject().put("id", it.id).put("kind", it.kind).put("title", it.title).put("date", it.date)
        .put("icon", it.icon).put("deleted", it.deleted).put("at", it.at)
})

fun itemsFromJson(array: JSONArray?): List<Item> = (0 until (array?.length() ?: 0)).map { i ->
    val o = array!!.getJSONObject(i)
    Item(
        o.getString("id"), o.getString("kind"), o.optString("title"), o.optString("date"),
        o.optString("icon"), o.optBoolean("deleted"), o.optLong("at"),
    )
}

package com.miguel.parejawidget.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Algo que agregan los dos en «Nosotros»: una fecha de una sola vez ([PLAN]) o que vuelve cada año ([DATE]) o cada
 * mes ([MONTH]).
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
    /** Solo de los deseos: ya se cumplió. */
    val done: Boolean = false,
) {
    fun removed(now: Long) = Item(id, kind, deleted = true, at = now)

    companion object {
        const val PLAN = "plan"
        const val DATE = "date"
        /** Tipo aparte y no un dato de [DATE]: la 0.22 reescribe los ítems sin los campos que no conoce. */
        const val MONTH = "month"
        const val WISH = "wish"
        /** Deseos a la vista, cumplidos incluidos. */
        const val MAX_WISHES = 100
        /** Cuántas puede haber a la vista: el perfil entero va en un documento de Firestore. */
        const val MAX = 50
    }
}

/**
 * Une dos copias por id. A la misma hora gana la que dice «cumplido» (una app anterior a los deseos guarda el ítem sin
 * ese dato, con la misma hora) y, si no, [mine].
 */
fun mergeItems(mine: List<Item>, theirs: List<Item>): List<Item> =
    (mine + theirs).groupBy { it.id }.values.map { copies -> copies.maxWith(compareBy({ it.at }, { it.done })) }

fun itemsToJson(items: List<Item>) = JSONArray(items.map {
    JSONObject().put("id", it.id).put("kind", it.kind).put("title", it.title).put("date", it.date)
        .put("icon", it.icon).put("deleted", it.deleted).put("at", it.at).put("done", it.done)
})

fun itemsFromJson(array: JSONArray?): List<Item> = (0 until (array?.length() ?: 0)).map { i ->
    val o = array!!.getJSONObject(i)
    Item(
        o.getString("id"), o.getString("kind"), o.optString("title"), o.optString("date"),
        o.optString("icon"), o.optBoolean("deleted"), o.optLong("at"), o.optBoolean("done"),
    )
}

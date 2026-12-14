package com.miguel.parejawidget.data

import org.json.JSONArray
import org.json.JSONObject

/** Los toques que se pueden mandar. [notice] completa «Ana …» en el aviso. */
enum class Nudge(val id: String, val emoji: String, val label: String, val notice: String) {
    THINK("think", "💗", "Pienso en ti", "está pensando en ti"),
    MISS("miss", "🥺", "Te extraño", "te extraña"),
    KISS("kiss", "😘", "Un beso", "te mandó un beso"),
    HUG("hug", "🤗", "Un abrazo", "te mandó un abrazo"),
    NIGHT("night", "🌙", "Buenas noches", "te desea buenas noches");

    companion object {
        /** Sin tipo o con uno que esta versión no conoce, es un «Pienso en ti». */
        fun of(id: String) = entries.firstOrNull { it.id == id } ?: THINK
    }
}

/** Un renglón del historial propio: un estado ([kind] = [MOOD]) o un toque (el id de su [Nudge]). */
data class Event(val kind: String, val at: Long, val emoji: String = "", val text: String = "") {
    companion object {
        const val MOOD = "mood"
        /** Cuántos guarda cada teléfono: el perfil entero va en un documento de Firestore. */
        const val MAX = 30
    }
}

fun eventsToJson(events: List<Event>) = JSONArray(events.map {
    JSONObject().put("kind", it.kind).put("at", it.at).put("emoji", it.emoji).put("text", it.text)
})

fun eventsFromJson(array: JSONArray?): List<Event> = (0 until (array?.length() ?: 0)).map { i ->
    val o = array!!.getJSONObject(i)
    Event(o.getString("kind"), o.optLong("at"), o.optString("emoji"), o.optString("text"))
}

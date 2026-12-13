package com.miguel.parejawidget.data

import org.json.JSONObject

/**
 * Lo que cada quien publica de sí en «Nosotros», aparte de la foto. La fecha de inicio y la cuenta atrás son de
 * los dos: cada teléfono guarda su copia con la hora del cambio y vale la más nueva. Fechas en `aaaa-mm-dd`.
 */
data class Profile(
    val name: String = "",
    val birthday: String = "",
    val mood: String = "",
    val moodText: String = "",
    val moodAt: Long = 0,
    /** Hora del último «Pienso en ti». */
    val nudge: Long = 0,
    val since: String = "",
    val sinceAt: Long = 0,
    val plan: String = "",
    val planDate: String = "",
    val planAt: Long = 0,
) {
    /** Se queda con lo compartido que [other] haya cambiado después. */
    fun adopt(other: Profile): Profile {
        var p = this
        if (other.sinceAt > sinceAt) p = p.copy(since = other.since, sinceAt = other.sinceAt)
        if (other.planAt > planAt) p = p.copy(plan = other.plan, planDate = other.planDate, planAt = other.planAt)
        return p
    }

    /** Al desvincular queda solo lo propio; lo de la relación se olvida. */
    fun alone() = Profile(name = name, birthday = birthday)

    fun toJson(): String = JSONObject()
        .put("name", name).put("birthday", birthday)
        .put("mood", mood).put("moodText", moodText).put("moodAt", moodAt)
        .put("nudge", nudge)
        .put("since", since).put("sinceAt", sinceAt)
        .put("plan", plan).put("planDate", planDate).put("planAt", planAt)
        .toString()

    companion object {
        fun fromJson(json: String): Profile = runCatching {
            val o = JSONObject(json)
            Profile(
                o.optString("name"), o.optString("birthday"),
                o.optString("mood"), o.optString("moodText"), o.optLong("moodAt"),
                o.optLong("nudge"),
                o.optString("since"), o.optLong("sinceAt"),
                o.optString("plan"), o.optString("planDate"), o.optLong("planAt"),
            )
        }.getOrDefault(Profile())
    }
}

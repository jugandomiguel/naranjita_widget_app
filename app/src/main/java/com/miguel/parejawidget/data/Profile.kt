package com.miguel.parejawidget.data

import org.json.JSONObject

/**
 * Lo que cada quien publica de sí en «Nosotros», aparte de la foto. La fecha de inicio, las fechas y las cuentas
 * atrás son de los dos: cada teléfono guarda su copia con la hora del cambio y vale la más nueva. Fechas en `aaaa-mm-dd`.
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
    val items: List<Item> = emptyList(),
) {
    /** Se queda con lo compartido que [other] haya cambiado después. */
    fun adopt(other: Profile): Profile {
        var p = this
        if (other.sinceAt > sinceAt) p = p.copy(since = other.since, sinceAt = other.sinceAt)
        if (other.planAt > planAt) p = p.copy(plan = other.plan, planDate = other.planDate, planAt = other.planAt)
        return p.copy(items = mergeItems(items, other.items))
    }

    /**
     * Lo que se ve. La cuenta atrás única de antes (`plan`) entra como un ítem de id fijo: así los dos teléfonos
     * coinciden y lo que se cambie desde una app vieja sigue llegando.
     */
    fun visibleItems(): List<Item> {
        val old = if (planAt > 0) listOf(Item("plan", Item.PLAN, plan, planDate, deleted = planDate.isEmpty(), at = planAt))
        else emptyList()
        return mergeItems(items, old).filterNot { it.deleted }
    }

    /** Agrega o reemplaza por id. */
    fun put(item: Item) = copy(items = items.filterNot { it.id == item.id } + item)

    /** Al desvincular queda solo lo propio; lo de la relación se olvida. */
    fun alone() = Profile(name = name, birthday = birthday)

    fun toJson(): String = JSONObject()
        .put("name", name).put("birthday", birthday)
        .put("mood", mood).put("moodText", moodText).put("moodAt", moodAt)
        .put("nudge", nudge)
        .put("since", since).put("sinceAt", sinceAt)
        .put("plan", plan).put("planDate", planDate).put("planAt", planAt)
        .put("items", itemsToJson(items))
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
                itemsFromJson(o.optJSONArray("items")),
            )
        }.getOrDefault(Profile())
    }
}

package com.miguel.parejawidget.data

import java.time.LocalDate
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
    /** Hora del último toque; qué toque fue va en [nudgeKind] (una app vieja los ve todos como «Pienso en ti»). */
    val nudge: Long = 0,
    val since: String = "",
    val sinceAt: Long = 0,
    val plan: String = "",
    val planDate: String = "",
    val planAt: Long = 0,
    val items: List<Item> = emptyList(),
    val nudgeKind: String = "",
    /** Estados y toques propios, del más viejo al más nuevo. */
    val log: List<Event> = emptyList(),
) {
    fun withMood(emoji: String, text: String, now: Long): Profile {
        val p = copy(mood = emoji, moodText = text, moodAt = now)
        return if (emoji.isEmpty() && text.isEmpty()) p else p.logged(Event(Event.MOOD, now, emoji, text))
    }

    fun withNudge(kind: Nudge, now: Long) = copy(nudge = now, nudgeKind = kind.id).logged(Event(kind.id, now))

    private fun logged(event: Event) = copy(log = (log + event).takeLast(Event.MAX))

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

    /** Los deseos a la vista: primero los pendientes, lo último agregado o cumplido arriba. */
    fun wishes() = visibleItems().filter { it.kind == Item.WISH }.sortedWith(compareBy<Item> { it.done }.thenByDescending { it.at })

    /**
     * La fecha más cercana para el widget y cuántos días faltan: las propias, el aniversario y el cumpleaños de la
     * pareja. `null` si no hay ninguna por venir.
     */
    fun nextDate(partner: Profile, partnerName: String, today: LocalDate): Pair<String, Long>? {
        val own = visibleItems().mapNotNull { item ->
            val days = when (item.kind) {
                Item.DATE -> daysUntilAnnual(item.date, today)
                Item.MONTH -> daysUntilMonthly(item.date, today)
                Item.PLAN -> daysUntil(item.date, today)
                else -> null
            }
            days?.let { item.title to it }
        }
        // El día en que empezaron no es un aniversario todavía.
        val anniversary = daysSince(since, today)?.takeIf { it > 0 }?.let { daysUntilAnnual(since, today) }
        return (own + listOfNotNull(
            anniversary?.let { "Aniversario" to it },
            daysUntilAnnual(partner.birthday, today)?.let { "Cumpleaños de $partnerName" to it },
        )).minByOrNull { it.second }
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
        .put("nudgeKind", nudgeKind).put("log", eventsToJson(log))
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
                o.optString("nudgeKind"), eventsFromJson(o.optJSONArray("log")),
            )
        }.getOrDefault(Profile())
    }
}

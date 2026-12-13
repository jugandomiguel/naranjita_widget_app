package com.miguel.parejawidget.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** `naranjita_enviada_<ts>.jpg` / `naranjita_recibida_<ts>.jpg`; MediaStore puede añadir " (1)". */
fun tsFromName(name: String): Long? =
    Regex("""^naranjita_(?:enviada|recibida)_(\d+)""").find(name)?.groupValues?.get(1)?.toLongOrNull()

/** Si [hour] cae en el horario; [to] queda fuera, puede cruzar la medianoche e iguales = todo el día. */
fun inHours(hour: Int, from: Int, to: Int): Boolean = when {
    from == to -> true
    from < to -> hour >= from && hour < to
    else -> hour >= from || hour < to
}

/** Lo que se mandaron hace una semana, un mes y un año; sin los plazos vacíos. */
fun <T> memories(items: List<T>, ts: (T) -> Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Pair<String, List<T>>> {
    fun date(t: Long): LocalDate = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
    val today = date(now)
    val byDay = items.groupBy { date(ts(it)) }
    return listOf(
        "Hace una semana" to today.minusWeeks(1),
        "Hace un mes" to today.minusMonths(1),
        "Hace un año" to today.minusYears(1),
    ).mapNotNull { (label, day) -> byDay[day]?.let { label to it } }
}

/** Encabezado de la galería: Hoy, Ayer o la fecha (con año solo si no es el actual). */
fun dayLabel(ts: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    fun date(t: Long): LocalDate = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
    val day = date(ts); val today = date(now)
    return when (day) {
        today -> "Hoy"
        today.minusDays(1) -> "Ayer"
        else -> {
            val pattern = if (day.year == today.year) "d 'de' MMMM" else "d 'de' MMMM 'de' yyyy"
            day.format(DateTimeFormatter.ofPattern(pattern, Locale.forLanguageTag("es")))
        }
    }
}

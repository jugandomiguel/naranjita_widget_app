package com.miguel.parejawidget.data

import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** `naranjita_enviada_<ts>.jpg` / `naranjita_recibida_<ts>.jpg` (en la 0.1, `naranjita_<ts>.jpg`); MediaStore puede añadir " (1)". */
fun tsFromName(name: String): Long? =
    Regex("""^naranjita_(?:enviada_|recibida_)?(\d+)""").find(name)?.groupValues?.get(1)?.toLongOrNull()

private val OWN_NAME =
    Regex("""^(naranjita_(?:\d+|enviada_\d+|recibida_\d+(?:_[0-9a-f]{8})?))(?: ?\(\d+\)|~\d+)?\.(jpe?g|mp4)$""", RegexOption.IGNORE_CASE)

/** El nombre con que lo guardó la app, sin lo que se añade a un archivo repetido; `null` si no es de los suyos. */
fun canonicalName(name: String): String? =
    OWN_NAME.find(name)?.destructured?.let { (base, ext) -> base.lowercase() + if (ext.equals("mp4", true)) ".mp4" else ".jpg" }

/** Marca de una pareja para el nombre de lo que manda, sin revelar el id. */
fun coupleTag(coupleId: String): String =
    MessageDigest.getInstance("SHA-256").digest(coupleId.toByteArray()).take(4).joinToString("") { "%02x".format(it) }

fun receivedName(ts: Long, tag: String, video: Boolean) = "naranjita_recibida_${ts}_$tag" + if (video) ".mp4" else ".jpg"

/** Si lo recibido es de la pareja actual. Sin marca (antes de la 0.13.1) es de la que había al actualizar, [legacy]. */
fun fromPartner(name: String, current: String?, legacy: String): Boolean =
    current != null && (Regex("""^naranjita_recibida_\d+_([0-9a-f]{8})""").find(name)?.groupValues?.get(1) ?: legacy) == current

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

fun parseDay(day: String): LocalDate? = runCatching { LocalDate.parse(day) }.getOrNull()

/** Días desde [day] (hoy = 0); null sin fecha o si es futura. */
fun daysSince(day: String, today: LocalDate): Long? =
    parseDay(day)?.let { ChronoUnit.DAYS.between(it, today) }?.takeIf { it >= 0 }

/** Días que faltan para [day] (hoy = 0); null sin fecha o si ya pasó. */
fun daysUntil(day: String, today: LocalDate): Long? =
    parseDay(day)?.let { ChronoUnit.DAYS.between(today, it) }?.takeIf { it >= 0 }

/** El próximo múltiplo de 100 días juntos y cuánto falta para llegar (0 = hoy). */
fun nextMilestone(together: Long): Pair<Long, Long> {
    val goal = maxOf(1L, (together + 99) / 100) * 100
    return goal to goal - together
}

/** Días hasta que vuelva a caer esa fecha; el 29 de febrero cae el 28 en años no bisiestos. */
fun daysUntilAnnual(day: String, today: LocalDate): Long? = parseDay(day)?.let {
    var next = it.withYear(today.year)
    if (next < today) next = it.withYear(today.year + 1)
    ChronoUnit.DAYS.between(today, next)
}

/** Días hasta que vuelva a caer ese día del mes; en los meses que no lo tienen, cae el último. */
fun daysUntilMonthly(day: String, today: LocalDate): Long? = parseDay(day)?.let {
    fun inMonth(month: YearMonth) = month.atDay(minOf(it.dayOfMonth, month.lengthOfMonth()))
    val month = YearMonth.from(today)
    var next = inMonth(month)
    if (next < today) next = inMonth(month.plusMonths(1))
    ChronoUnit.DAYS.between(today, next)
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

/** A qué hora se publicó algo: «6:05 pm». */
fun publishedTime(ts: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val t = Instant.ofEpochMilli(ts).atZone(zone)
    val hour = (t.hour % 12).let { if (it == 0) 12 else it }
    return "%d:%02d %s".format(hour, t.minute, if (t.hour < 12) "am" else "pm")
}

/** Duración de un video: «0:07». */
fun durationLabel(ms: Long): String = ((ms + 500) / 1000).let { "%d:%02d".format(it / 60, it % 60) }

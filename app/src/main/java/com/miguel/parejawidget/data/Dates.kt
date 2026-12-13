package com.miguel.parejawidget.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** `naranjita_enviada_<ts>.jpg` / `naranjita_recibida_<ts>.jpg`; MediaStore puede añadir " (1)". */
fun tsFromName(name: String): Long? =
    Regex("""^naranjita_(?:enviada|recibida)_(\d+)""").find(name)?.groupValues?.get(1)?.toLongOrNull()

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

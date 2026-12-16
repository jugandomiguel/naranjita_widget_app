package com.miguel.parejawidget

import com.miguel.parejawidget.data.dayLabel
import com.miguel.parejawidget.data.daysUntilMonthly
import com.miguel.parejawidget.data.inHours
import com.miguel.parejawidget.data.memories
import com.miguel.parejawidget.data.tsFromName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

class DatesTest {
    private fun at(y: Int, m: Int, d: Int, h: Int) = LocalDateTime.of(y, m, d, h, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test fun cadaMes() {
        fun until(day: String, today: String) = daysUntilMonthly(day, LocalDate.parse(today))
        assertEquals(0L, until("2026-03-06", "2026-12-06"))
        assertEquals(21L, until("2026-03-06", "2026-12-16"))
        assertEquals(4L, until("2026-03-20", "2026-12-16"))
        // El 31 cae el último día de los meses más cortos.
        assertEquals(0L, until("2026-01-31", "2026-02-28"))
        assertEquals(0L, until("2026-01-31", "2028-02-29"))
        assertEquals(30L, until("2026-01-31", "2026-03-01"))
        assertNull(until("", "2026-12-16"))
    }

    @Test fun etiquetas() {
        val now = at(2026, 12, 13, 1)
        assertEquals("Hoy", dayLabel(at(2026, 12, 13, 0), now, ZoneOffset.UTC))
        assertEquals("Ayer", dayLabel(at(2026, 12, 12, 23), now, ZoneOffset.UTC))
        assertEquals("3 de diciembre", dayLabel(at(2026, 12, 3, 12), now, ZoneOffset.UTC))
        assertEquals("31 de diciembre de 2025", dayLabel(at(2025, 12, 31, 12), now, ZoneOffset.UTC))
    }

    @Test fun recuerdos() {
        val now = at(2026, 12, 13, 1)
        val items = listOf(at(2026, 12, 6, 23), at(2026, 11, 13, 12), at(2025, 12, 13, 8), at(2026, 12, 7, 0), now)
        assertEquals(
            listOf("Hace una semana" to listOf(items[0]), "Hace un mes" to listOf(items[1]), "Hace un año" to listOf(items[2])),
            memories(items, { it }, now, ZoneOffset.UTC),
        )
        assertEquals(emptyList<Pair<String, List<Long>>>(), memories(listOf(now), { it }, now, ZoneOffset.UTC))
    }

    @Test fun horario() {
        assertTrue(inHours(9, 9, 21))
        assertFalse(inHours(21, 9, 21))
        assertFalse(inHours(8, 9, 21))
        assertTrue(inHours(23, 22, 6))
        assertTrue(inHours(5, 22, 6))
        assertFalse(inHours(12, 22, 6))
        assertTrue(inHours(3, 9, 9))
    }

    @Test fun fechaDelNombre() {
        assertEquals(1234L, tsFromName("naranjita_enviada_1234.jpg"))
        assertEquals(99L, tsFromName("naranjita_recibida_99 (1).jpg"))
        assertNull(tsFromName("IMG_2026.jpg"))
    }

    @org.junit.Test fun horaDePublicacion() {
        val z = java.time.ZoneId.of("UTC")
        fun at(s: String) = com.miguel.parejawidget.data.publishedTime(java.time.Instant.parse(s).toEpochMilli(), z)
        org.junit.Assert.assertEquals("6:05 pm", at("2026-12-14T18:05:00Z"))
        org.junit.Assert.assertEquals("12:03 am", at("2026-12-16T00:03:00Z"))
        org.junit.Assert.assertEquals("12:30 pm", at("2026-12-16T12:30:00Z"))
        org.junit.Assert.assertEquals("0:07", com.miguel.parejawidget.data.durationLabel(7_200))
        org.junit.Assert.assertEquals("1:05", com.miguel.parejawidget.data.durationLabel(65_000))
    }
}

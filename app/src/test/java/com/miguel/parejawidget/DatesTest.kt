package com.miguel.parejawidget

import com.miguel.parejawidget.data.dayLabel
import com.miguel.parejawidget.data.tsFromName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class DatesTest {
    private fun at(y: Int, m: Int, d: Int, h: Int) = LocalDateTime.of(y, m, d, h, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test fun etiquetas() {
        val now = at(2026, 12, 13, 1)
        assertEquals("Hoy", dayLabel(at(2026, 12, 13, 0), now, ZoneOffset.UTC))
        assertEquals("Ayer", dayLabel(at(2026, 12, 12, 23), now, ZoneOffset.UTC))
        assertEquals("3 de diciembre", dayLabel(at(2026, 12, 3, 12), now, ZoneOffset.UTC))
        assertEquals("31 de diciembre de 2025", dayLabel(at(2025, 12, 31, 12), now, ZoneOffset.UTC))
    }

    @Test fun fechaDelNombre() {
        assertEquals(1234L, tsFromName("naranjita_enviada_1234.jpg"))
        assertEquals(99L, tsFromName("naranjita_recibida_99 (1).jpg"))
        assertNull(tsFromName("IMG_2026.jpg"))
    }
}

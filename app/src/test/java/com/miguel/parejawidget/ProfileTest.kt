package com.miguel.parejawidget

import com.miguel.parejawidget.data.Profile
import com.miguel.parejawidget.data.daysSince
import com.miguel.parejawidget.data.daysUntil
import com.miguel.parejawidget.data.daysUntilAnnual
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ProfileTest {
    private val today = LocalDate.of(2026, 12, 14)

    @Test fun idaYVuelta() {
        val p = Profile("Ana \"la\" 🍊", "2000-02-29", "🥰", "te extraño", 5, 6, "2025-01-01", 7, "Cine", "2026-12-20", 8)
        assertEquals(p, Profile.fromJson(p.toJson()))
        assertEquals(Profile(), Profile.fromJson("no es json"))
    }

    @Test fun valeElUltimoCambio() {
        val mine = Profile(name = "yo", since = "2025-01-01", sinceAt = 10, plan = "Viaje", planDate = "2027-01-01", planAt = 10)
        val theirs = Profile(name = "tú", since = "2025-02-02", sinceAt = 20, planAt = 5)
        val merged = mine.adopt(theirs)
        assertEquals("2025-02-02", merged.since)
        assertEquals("Viaje", merged.plan)
        assertEquals("yo", merged.name)
        // Quitar la cuenta atrás después también cuenta como cambio.
        assertEquals("", mine.adopt(Profile(planAt = 30)).plan)
    }

    @Test fun dias() {
        assertEquals(0L, daysSince("2026-12-14", today))
        assertEquals(365L, daysSince("2025-12-14", today))
        assertNull(daysSince("2026-12-15", today))
        assertNull(daysSince("", today))
        assertEquals(0L, daysUntil("2026-12-14", today))
        assertEquals(6L, daysUntil("2026-12-20", today))
        assertNull(daysUntil("2026-12-13", today))
    }

    @Test fun cadaAno() {
        assertEquals(0L, daysUntilAnnual("2000-12-14", today))
        assertEquals(364L, daysUntilAnnual("2000-12-13", today))
        // El 29 de febrero se celebra el 28 cuando el año no es bisiesto.
        assertEquals(76L, daysUntilAnnual("2000-02-29", today))
        assertEquals(1L, daysUntilAnnual("2000-02-29", LocalDate.of(2028, 2, 28)))
        assertNull(daysUntilAnnual("", today))
    }
}

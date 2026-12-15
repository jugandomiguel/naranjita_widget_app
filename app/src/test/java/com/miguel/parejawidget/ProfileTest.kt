package com.miguel.parejawidget

import com.miguel.parejawidget.data.Event
import com.miguel.parejawidget.data.Item
import com.miguel.parejawidget.data.Nudge
import com.miguel.parejawidget.data.Profile
import com.miguel.parejawidget.data.nextMilestone
import com.miguel.parejawidget.data.daysSince
import com.miguel.parejawidget.data.daysUntil
import com.miguel.parejawidget.data.daysUntilAnnual
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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

    @Test fun cosasPropias() {
        val cine = Item("a", Item.PLAN, "Cine", "2026-12-20", "🍿", at = 10)
        val beso = Item("b", Item.DATE, "Primer beso", "2025-03-03", "❤️", at = 10)
        val mine = Profile().put(cine)
        val theirs = Profile().put(beso).put(cine.copy(title = "Teatro", at = 20))
        assertEquals(mine.put(cine), Profile.fromJson(mine.toJson()))
        assertEquals(setOf("Teatro", "Primer beso"), mine.adopt(theirs).visibleItems().map { it.title }.toSet())
        // Lo borrado no vuelve con la copia vieja del otro teléfono.
        val gone = mine.put(cine.removed(30))
        assertEquals(listOf("Primer beso"), gone.adopt(theirs).visibleItems().map { it.title })
        assertEquals(listOf("Primer beso"), theirs.adopt(gone).visibleItems().map { it.title })
    }

    @Test fun cuentaAtrasDeAntes() {
        val old = Profile(plan = "Viaje", planDate = "2027-01-01", planAt = 10)
        assertEquals(listOf("Viaje"), old.visibleItems().map { it.title })
        // Cambiarla aquí gana a la de antes; cambiarla después desde una app vieja también llega.
        val edited = old.put(old.visibleItems().single().copy(title = "Playa", at = 20))
        assertEquals(listOf("Playa"), edited.visibleItems().map { it.title })
        assertEquals(listOf("Monte"), edited.adopt(old.copy(plan = "Monte", planAt = 30)).visibleItems().map { it.title })
        assertEquals(emptyList<Item>(), edited.adopt(Profile(planAt = 30)).visibleItems())
        assertEquals(emptyList<Item>(), Profile.fromJson("{}").visibleItems())
    }

    @Test fun toquesEHistorial() {
        val p = Profile().withMood("🦊", "aquí", 1).withNudge(Nudge.KISS, 2).withMood("", "", 3)
        assertEquals(listOf(Event(Event.MOOD, 1, "🦊", "aquí"), Event("kiss", 2)), p.log)
        assertEquals(p, Profile.fromJson(p.toJson()))
        // Lo de la pareja no se mezcla con lo propio, y al desvincular se olvida.
        assertEquals(p.log, p.adopt(Profile().withNudge(Nudge.HUG, 9)).log)
        assertEquals(emptyList<Event>(), p.alone().log)
        val many = (1..40L).fold(Profile()) { acc, t -> acc.withNudge(Nudge.THINK, t) }
        assertEquals((11..40L).toList(), many.log.map { it.at })
        assertEquals(Nudge.THINK, Nudge.of(Profile.fromJson("{}").nudgeKind))
    }

    @Test fun deseos() {
        val playa = Item("a", Item.WISH, "Ir a la playa", at = 10)
        val cine = Item("b", Item.WISH, "Cine", at = 20)
        val mine = Profile().put(playa).put(cine)
        assertEquals(listOf("Cine", "Ir a la playa"), mine.wishes().map { it.title })
        // Los cumplidos van al final y llegan al otro teléfono.
        val done = mine.put(cine.copy(done = true, at = 30))
        assertEquals(listOf("a", "b"), mine.adopt(done).wishes().map { it.id })
        assertEquals(true, Profile.fromJson(done.toJson()).wishes().last().done)
        // Una app anterior a los deseos devuelve el ítem sin «cumplido» y a la misma hora.
        val stripped = Profile().put(cine.copy(at = 30))
        assertEquals(true, stripped.adopt(done).wishes().single { it.id == "b" }.done)
        assertEquals(true, done.adopt(stripped).wishes().single { it.id == "b" }.done)
        // Desmarcar después sí gana.
        assertEquals(false, done.adopt(Profile().put(cine.copy(at = 40))).wishes().first().done)
        assertEquals(listOf("a"), mine.put(cine.removed(50)).wishes().map { it.id })
    }

    @Test fun proximaFecha() {
        assertNull(Profile().nextDate(Profile(), "Ana", today))
        val me = Profile(since = "2025-12-20").put(Item("a", Item.PLAN, "Cine", "2026-12-30", at = 1))
            .put(Item("w", Item.WISH, "Playa", at = 1))
        assertEquals("Aniversario" to 6L, me.nextDate(Profile(), "Ana", today))
        assertEquals("Cumpleaños de Ana" to 0L, me.nextDate(Profile(birthday = "2000-12-14"), "Ana", today))
        assertEquals("Cine" to 16L, me.copy(since = "").nextDate(Profile(), "Ana", today))
    }

    @Test fun hitos() {
        assertEquals(100L to 92L, nextMilestone(8))
        assertEquals(100L to 0L, nextMilestone(100))
        assertEquals(200L to 99L, nextMilestone(101))
        assertEquals(500L to 1L, nextMilestone(499))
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

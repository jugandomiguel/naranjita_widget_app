package com.miguel.parejawidget

import com.miguel.parejawidget.data.History
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class HistoryTest {
    @Test fun undoVuelveAlPasoAnterior() {
        val h = History("a")
        h.change("b"); h.change("c")
        h.undo()
        assertEquals("b", h.current)
        h.undo(); h.undo()
        assertEquals("a", h.current)
        assertFalse(h.canUndo)
    }

    @Test fun repetirElMismoEstadoNoGuardaPaso() {
        val h = History("a")
        h.change("a")
        assertFalse(h.canUndo)
    }

    @Test fun elLimiteDescartaLoMasViejo() {
        val h = History(0, limit = 2)
        (1..5).forEach { h.change(it) }
        repeat(5) { h.undo() }
        assertEquals(3, h.current)
    }
}

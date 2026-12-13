package com.miguel.parejawidget

import com.miguel.parejawidget.data.MAX_RECENT
import com.miguel.parejawidget.data.addRecent
import org.junit.Assert.assertEquals
import org.junit.Test

class ColorsTest {
    @Test fun elNuevoVaPrimeroSinRepetirse() = assertEquals(listOf(3, 1, 2), addRecent(listOf(1, 2, 3), 3))

    @Test fun soloSeGuardanLosUltimos() {
        val recent = (1..20).fold(emptyList<Int>()) { list, color -> addRecent(list, color) }
        assertEquals((20 downTo 21 - MAX_RECENT).toList(), recent)
    }
}

package com.miguel.parejawidget

import com.miguel.parejawidget.data.Point
import com.miguel.parejawidget.data.arrowHead
import com.miguel.parejawidget.data.resample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushesTest {
    @Test fun lasMuestrasVanParejasAunqueLosPuntosNo() = assertEquals(
        listOf(0f, 10f, 20f, 30f),
        resample(listOf(Point(0f, 0f), Point(3f, 0f), Point(4f, 0f), Point(27f, 0f), Point(31f, 0f)), 10f).map { it.x },
    )

    @Test fun alAlargarElTrazoLasPrimerasMuestrasNoCambian() {
        val short = listOf(Point(0f, 0f), Point(13f, 7f))
        val before = resample(short, 4f)
        assertEquals(before, resample(short + Point(40f, 9f), 4f).take(before.size))
    }

    @Test fun laFlechaApuntaHaciaDondeSeIba() {
        val (left, right) = arrowHead(listOf(Point(0f, 0f), Point(100f, 0f)), 20f)!!
        assertTrue(left.x < 100f && right.x < 100f) // las alas quedan por detrás de la punta
        assertEquals(left.y, -right.y, 0.01f)
    }

    @Test fun unPuntoNoTieneFlecha() = assertNull(arrowHead(listOf(Point(5f, 5f)), 20f))
}

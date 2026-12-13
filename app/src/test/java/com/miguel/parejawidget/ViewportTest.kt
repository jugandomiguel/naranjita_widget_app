package com.miguel.parejawidget

import com.miguel.parejawidget.data.CANVAS_SIZE
import com.miguel.parejawidget.data.MAX_ZOOM
import com.miguel.parejawidget.data.Point
import com.miguel.parejawidget.data.Viewport
import org.junit.Assert.assertEquals
import org.junit.Test

class ViewportTest {
    private val side = 540f // medio píxel de pantalla por unidad del lienzo

    @Test fun sinZoomSoloEscala() = assertEquals(Point(200f, 400f), Viewport().toCanvas(100f, 200f, side))

    @Test fun elPellizcoNoMueveLoQueHayBajoLosDedos() {
        val zoomed = Viewport().transform(100f, 200f, 2f, 0f, 0f, side)
        assertEquals(2f, zoomed.zoom)
        assertEquals(Point(200f, 400f), zoomed.toCanvas(100f, 200f, side))
    }

    @Test fun arrastrarDesplazaLaVista() {
        val start = Viewport().transform(270f, 270f, 2f, 0f, 0f, side)
        val moved = start.transform(270f, 270f, 1f, 50f, 0f, side)
        assertEquals(start.x - 50f, moved.x, 0.01f)
    }

    @Test fun noSeSaleDelLienzoNiDeLosLimites() {
        val far = Viewport().transform(540f, 540f, 100f, -9000f, -9000f, side)
        assertEquals(MAX_ZOOM, far.zoom)
        assertEquals(CANVAS_SIZE, far.toCanvas(side, side, side).x, 0.01f)
        assertEquals(Viewport(), far.transform(0f, 0f, 0.001f, 500f, 500f, side))
    }
}

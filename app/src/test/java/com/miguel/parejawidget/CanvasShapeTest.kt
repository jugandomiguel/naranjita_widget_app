package com.miguel.parejawidget

import com.miguel.parejawidget.data.CANVAS_SIZE
import com.miguel.parejawidget.data.Point
import com.miguel.parejawidget.data.Viewport
import com.miguel.parejawidget.data.canvasSize
import org.junit.Assert.assertEquals
import org.junit.Test

class CanvasShapeTest {
    @Test fun elLadoLargoMideLoMismoEnCualquierForma() {
        assertEquals(CANVAS_SIZE to 810f, canvasSize(4000, 3000))
        assertEquals(810f to CANVAS_SIZE, canvasSize(3000, 4000))
        assertEquals(CANVAS_SIZE to CANVAS_SIZE, canvasSize(500, 500))
    }

    /** En vertical, el zoom se detiene en los bordes de cada eje. */
    @Test fun elZoomRespetaLaFormaDelLienzo() {
        val view = Viewport(width = 810f, height = 1080f)
        val far = view.transform(405f, 540f, 2f, -9000f, -9000f, 810f)
        assertEquals(Point(810f, 1080f), far.toCanvas(810f, 1080f, 810f))
        assertEquals(Point(405f, 540f), view.center)
    }
}

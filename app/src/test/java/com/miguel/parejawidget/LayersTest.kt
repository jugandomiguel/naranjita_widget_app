package com.miguel.parejawidget

import com.miguel.parejawidget.data.*
import org.junit.Assert.assertEquals
import org.junit.Test

class LayersTest {
    private fun line(x: Float, brush: Brush = Brush.PEN) = Line(listOf(Point(x, 0f)), 0, 1f, brush)
    private val sticker = Sticker("hola", 0f, 0f, 100f)

    @Test fun losTrazosSeguidosVanJuntosYTrasUnStickerEmpiezaOtraCapaEncima() {
        val drawing = Drawing().draw(line(1f)).draw(line(2f)).add(sticker).draw(line(3f))
        assertEquals(listOf(Strokes(listOf(line(1f), line(2f))), sticker, Strokes(listOf(line(3f)))), drawing.layers)
    }

    @Test fun elBorradorEntraEnTodasLasCapasDeTrazosYNoCreaNinguna() {
        val rubber = line(9f, Brush.ERASER)
        val drawing = Drawing().draw(line(1f)).add(sticker).draw(line(2f)).draw(rubber)
        assertEquals(listOf(Strokes(listOf(line(1f), rubber)), sticker, Strokes(listOf(line(2f), rubber))), drawing.layers)
        assertEquals(Drawing().add(sticker), Drawing().add(sticker).draw(rubber))
    }

    @Test fun subirYBajarCambianElOrdenYEnLosExtremosNoHacenNada() {
        val strokes = Strokes(listOf(line(1f)))
        val drawing = Drawing(layers = listOf(strokes, sticker))
        assertEquals(listOf(sticker, strokes), drawing.moved(0, 1).layers)
        assertEquals(listOf(sticker, strokes), drawing.moved(1, -1).layers)
        assertEquals(drawing, drawing.moved(1, 1))
        assertEquals(drawing, drawing.moved(0, -1))
    }
}

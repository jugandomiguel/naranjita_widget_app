package com.miguel.parejawidget

import com.miguel.parejawidget.data.Crop
import com.miguel.parejawidget.data.Placement
import com.miguel.parejawidget.data.recrop
import org.junit.Assert.assertEquals
import org.junit.Test

class CropTest {
    private fun assertCrop(expected: Crop, actual: Crop) {
        assertEquals(expected.left, actual.left, 0.001f)
        assertEquals(expected.top, actual.top, 0.001f)
        assertEquals(expected.right, actual.right, 0.001f)
        assertEquals(expected.bottom, actual.bottom, 0.001f)
    }

    @Test fun unLadoNoSaleDeLaFotoNiCruzaAlOtro() {
        assertCrop(Crop(0.9f, 0f, 1f, 1f), Crop().drag(2f, 0f, l = true, t = false, r = false, b = false))
        assertCrop(Crop(), Crop().drag(-2f, 2f, l = true, t = false, r = false, b = true))
    }

    @Test fun moverElMarcoConservaSuTamano() {
        val moved = Crop(0.25f, 0.25f, 0.75f, 0.75f).drag(1f, -1f, l = true, t = true, r = true, b = true)
        assertCrop(Crop(0.5f, 0f, 1f, 0.5f), moved)
    }

    @Test fun elEspejoEsReversible() {
        val crop = Crop(0.1f, 0.2f, 0.5f, 0.9f)
        assertCrop(Crop(0.5f, 0.2f, 0.9f, 0.9f), crop.mirrored())
        assertCrop(crop, crop.mirrored().mirrored())
    }

    /** Foto de 1000×500 que mide 800 de largo; se queda la mitad derecha, cuyo centro está 200 a la derecha. */
    private fun rightHalf(angle: Float, flipped: Boolean) =
        recrop(Placement(540f, 540f, 800f), angle, flipped, 1000, 500, Crop(), Crop(left = 0.5f))

    private fun assertPlacement(x: Float, y: Float, size: Float, actual: Placement) {
        assertEquals(x, actual.x, 0.01f)
        assertEquals(y, actual.y, 0.01f)
        assertEquals(size, actual.size, 0.01f)
    }

    @Test fun loQueQuedaNoSaltaNiCambiaDeEscala() {
        assertPlacement(740f, 540f, 400f, rightHalf(0f, false))
        assertPlacement(540f, 740f, 400f, rightHalf(90f, false))
        assertPlacement(340f, 540f, 400f, rightHalf(0f, true))
    }
}

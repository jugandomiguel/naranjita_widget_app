package com.miguel.parejawidget

import com.miguel.parejawidget.data.fit
import com.miguel.parejawidget.data.snapAngle
import com.miguel.parejawidget.data.unrotate
import org.junit.Assert.assertEquals
import org.junit.Test

class StickerTest {
    @Test fun unToqueSobreUnTextoVerticalCaeDentroDeSuCajaHorizontal() {
        // Girado 90°, lo que está 100 debajo del centro era lo que estaba 100 a la derecha.
        val p = unrotate(540f, 640f, 540f, 540f, 90f)
        assertEquals(640f, p.x, 0.01f)
        assertEquals(540f, p.y, 0.01f)
    }

    @Test fun elImanEnderezaSoloCercaDeUnAnguloRecto() {
        assertEquals(0f, snapAngle(-4f), 0f)
        assertEquals(90f, snapAngle(93f), 0f)
        assertEquals(30f, snapAngle(30f), 0f)
    }

    @Test fun unaFotoConservaSuProporcionConElLadoLargoPedido() {
        assertEquals(700f to 525f, fit(1080, 810, 700f))
        assertEquals(525f to 700f, fit(810, 1080, 700f))
    }
}

package com.miguel.parejawidget

import com.miguel.parejawidget.data.Kind
import com.miguel.parejawidget.data.RestoreItem
import com.miguel.parejawidget.data.mirrorName
import com.miguel.parejawidget.data.missingItems
import com.miguel.parejawidget.data.nameKey
import com.miguel.parejawidget.data.canonicalName
import com.miguel.parejawidget.data.tsFromName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RestoreTest {
    @Test fun quitaLoQueSeAnadeAUnRepetido() {
        assertEquals("naranjita_enviada_123.jpg", canonicalName("naranjita_enviada_123.jpg"))
        for (extra in listOf(" (1)", "(2)", "~3"))
            assertEquals("naranjita_enviada_123.jpg", canonicalName("naranjita_enviada_123$extra.jpg"))
        assertEquals("naranjita_enviada_123.jpg", canonicalName("naranjita_enviada_123.JPEG"))
    }

    @Test fun conservaLaMarcaDeLaPareja() {
        assertEquals("naranjita_recibida_123_0a1b2c3d.mp4", canonicalName("naranjita_recibida_123_0a1b2c3d (1).mp4"))
        assertEquals("naranjita_recibida_123.jpg", canonicalName("naranjita_recibida_123.jpg"))
    }

    @Test fun losNombresDeLaPrimeraVersion() {
        assertEquals("naranjita_1797030394997.jpg", canonicalName("naranjita_1797030394997 (1).jpg"))
        assertEquals(1797030394997L, tsFromName("naranjita_1797030394997.jpg"))
    }

    @Test fun loAjenoNoVale() {
        for (name in listOf("IMG_2026.jpg", "naranjita_original_123.jpg", "naranjita_enviada_123.png", "naranjita_enviada_123-edited.jpg",
            "naranjita_enviada_.jpg", "../naranjita_enviada_123.jpg", "naranjita_enviada_123/../x.jpg"))
            assertNull(name, canonicalName(name))
    }

    private val tag = "0a1b2c3d"
    private fun item(name: String, hash: String, kind: Kind = Kind.PHOTO) = RestoreItem(hash, name, mirrorName(name, tag)!!, kind, 1, hash)

    @Test fun desdeElOtroTelefonoSeInvierteQuienEnvio() {
        assertEquals("naranjita_recibida_123_$tag.jpg", mirrorName("naranjita_enviada_123.jpg", tag))
        assertEquals("naranjita_enviada_123.mp4", mirrorName("naranjita_recibida_123_$tag.mp4", tag))
        assertEquals("naranjita_enviada_123.jpg", mirrorName("naranjita_recibida_123.jpg", tag))
        assertEquals("naranjita_123.jpg", mirrorName("naranjita_123.jpg", tag))
        assertNull(mirrorName("IMG_1.jpg", tag))
    }

    @Test fun soloSeMandaLoQueFalta() {
        val items = listOf(
            item("naranjita_enviada_1.jpg", "a"), // la tiene, guardada sin marca
            item("naranjita_enviada_2.jpg", "b"), // la tiene con otra hora: mismo contenido
            item("naranjita_recibida_3_$tag.mp4", "c", Kind.VIDEO),
            item("naranjita_enviada_4.jpg", "d"), item("naranjita_enviada_5.jpg", "e"), item("naranjita_enviada_6.jpg", "e"),
        )
        val missing = missingItems(items, setOf(nameKey("naranjita_recibida_1.jpg"), "b"))
        assertEquals(listOf("naranjita_recibida_5_$tag.jpg", "naranjita_recibida_4_$tag.jpg", "naranjita_enviada_3.mp4"), missing.map { it.name })
    }
}

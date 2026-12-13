package com.miguel.parejawidget

import com.miguel.parejawidget.data.contrast
import com.miguel.parejawidget.data.parseHex
import com.miguel.parejawidget.data.toHex
import com.miguel.parejawidget.data.whiten
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextTest {
    @Test fun sobreUnColorClaroSeEscribeEnNegroYSobreUnoOscuroEnBlanco() {
        assertEquals(0xFF000000.toInt(), contrast(0xFFFFFFFF.toInt()))
        assertEquals(0xFF000000.toInt(), contrast(0xFFFFEB3B.toInt()))
        assertEquals(-1, contrast(0xFF000000.toInt()))
        assertEquals(-1, contrast(0xFF3F51B5.toInt()))
    }

    @Test fun elCodigoHexVaYVuelveYSoloValeCompleto() {
        assertEquals(0xFF1A2B3C.toInt(), parseHex("#1a2B3c"))
        assertEquals("1A2B3C", toHex(0x801A2B3C.toInt()))
        assertNull(parseHex("1A2B3"))
        assertNull(parseHex("1A2B3G"))
        assertNull(parseHex("-1A2B3"))
    }

    @Test fun aclararNoTocaLaOpacidad() {
        assertEquals(0x80FFFFFF.toInt(), whiten(0x80000000.toInt(), 1f))
        assertEquals(0xFF7F7F7F.toInt(), whiten(0xFF000000.toInt(), 0.5f))
    }
}

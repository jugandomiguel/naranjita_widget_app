package com.miguel.parejawidget

import com.miguel.parejawidget.data.coupleTag
import com.miguel.parejawidget.data.fromPartner
import com.miguel.parejawidget.data.receivedName
import com.miguel.parejawidget.data.tsFromName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PartnerTagTest {
    private val a = coupleTag("pareja-a")
    private val b = coupleTag("pareja-b")

    @Test fun loRecibidoRecuerdaSuPareja() {
        val name = receivedName(123, a, video = false)
        assertEquals(123L, tsFromName(name))
        assertTrue(fromPartner(name, a, ""))
        assertFalse(fromPartner(name, b, b))
        assertFalse(fromPartner(name, null, a))
        assertTrue(fromPartner(name.replace(".jpg", " (1).jpg"), a, ""))
    }

    @Test fun loAntiguoEsDeLaParejaQueHabiaAlActualizar() {
        val name = "naranjita_recibida_123.mp4"
        assertTrue(fromPartner(name, a, a))
        assertFalse(fromPartner(name, b, a))
        assertFalse(fromPartner(name, a, ""))
    }
}

package com.miguel.parejawidget

import com.miguel.parejawidget.data.Backup
import com.miguel.parejawidget.data.Profile
import org.junit.Assert.*
import org.junit.Test

class BackupTest {
    private val copy = Backup(
        "c".repeat(32), ByteArray(32) { it.toByte() }, "dispositivo-1",
        Profile(name = "Ana", since = "2024-02-14", sinceAt = 5), Profile(name = "Beto"), "Mi vida", byteArrayOf(1, 2, 3),
    )
    private val file = copy.seal("contraseña larga", iterations = 1000)

    @Test fun seRecuperaTodo() {
        val back = Backup.open(file, "contraseña larga", iterations = 1000)!!
        assertEquals(copy.coupleId, back.coupleId)
        assertArrayEquals(copy.key, back.key)
        assertEquals(copy.deviceId, back.deviceId)
        assertEquals(copy.me, back.me)
        assertEquals(copy.partner, back.partner)
        assertEquals("Mi vida", back.partnerName)
        assertArrayEquals(copy.avatar, back.avatar)
    }

    @Test fun noSeAbreConOtraContrasenaNiSiCambioElArchivo() {
        assertNull(Backup.open(file, "contraseña larga.", iterations = 1000))
        val tocado = file.clone().also { it[it.size - 1] = (it.last() + 1).toByte() }
        assertNull(Backup.open(tocado, "contraseña larga", iterations = 1000))
        assertNull(Backup.open("cualquier cosa".toByteArray(), "contraseña larga", iterations = 1000))
    }

    @Test fun elArchivoNoEnsenaNadaYNoSeRepite() {
        val text = String(file, Charsets.ISO_8859_1)
        assertFalse(text.contains(copy.coupleId) || text.contains("Ana"))
        assertFalse(file.contentEquals(copy.seal("contraseña larga", iterations = 1000)))
    }
}

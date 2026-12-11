package com.miguel.parejawidget

import com.miguel.parejawidget.crypto.*
import org.junit.Assert.*
import org.junit.Test
import java.util.Random

class CryptoTest {
    private val key = Crypto.newKey()

    @Test fun roundTrip() {
        val d = "hola 💌".toByteArray()
        assertArrayEquals(d, Crypto.decrypt(key, Crypto.encrypt(key, d, "x"), "x"))
    }

    @Test fun wrongContextFails() {
        val c = Crypto.encrypt(key, byteArrayOf(1, 2, 3), "a")
        assertThrows(Exception::class.java) { Crypto.decrypt(key, c, "b") }
        assertThrows(Exception::class.java) { Crypto.decrypt(Crypto.newKey(), c, "a") }
    }

    @Test fun chunksRoundTripAcrossSizes() {
        for (size in listOf(0, 1, Chunker.CHUNK, Chunker.CHUNK + 1, 3 * Chunker.CHUNK + 17)) {
            val data = ByteArray(size).also { Random(size.toLong()).nextBytes(it) }
            val parts = Chunker.encrypt(key, "p1", data)
            assertTrue(parts.all { it.size < 1_000_000 })
            assertArrayEquals(data, Chunker.decrypt(key, "p1", parts))
        }
    }

    @Test fun chunksDetectReorderMissingAndOtherPhoto() {
        val data = ByteArray(3 * Chunker.CHUNK).also { Random(1).nextBytes(it) }
        val parts = Chunker.encrypt(key, "p1", data)
        assertThrows(Exception::class.java) { Chunker.decrypt(key, "p1", listOf(parts[1], parts[0], parts[2])) }
        assertThrows(Exception::class.java) { Chunker.decrypt(key, "p1", parts.dropLast(1)) }
        assertThrows(Exception::class.java) { Chunker.decrypt(key, "p2", parts) }
    }

    @Test fun pairingCode() {
        val id = PairingCode.newCoupleId()
        val (i, k) = PairingCode.decode(PairingCode.encode(id, key))!!
        assertEquals(id, i); assertArrayEquals(key, k)
        assertNull(PairingCode.decode("https://ejemplo.com")); assertNull(PairingCode.decode(null))
    }
}

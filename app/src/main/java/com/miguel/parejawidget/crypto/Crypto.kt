package com.miguel.parejawidget.crypto

import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** AES-256-GCM. El resultado es nonce(12) + cifrado + etiqueta(16). `aad` ata el dato a su contexto. */
object Crypto {
    private val rnd = SecureRandom()
    private const val NONCE = 12

    fun newKey(): ByteArray = ByteArray(32).also(rnd::nextBytes)

    fun encrypt(key: ByteArray, plain: ByteArray, aad: String): ByteArray {
        val nonce = ByteArray(NONCE).also(rnd::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        c.updateAAD(aad.toByteArray())
        return nonce + c.doFinal(plain)
    }

    fun decrypt(key: ByteArray, blob: ByteArray, aad: String): ByteArray {
        require(blob.size >= NONCE + 16) { "dato cifrado demasiado corto" }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, blob.copyOfRange(0, NONCE)))
        c.updateAAD(aad.toByteArray())
        return c.doFinal(blob, NONCE, blob.size - NONCE)
    }
}

/** Parte un archivo en trozos de 900 KiB y cifra cada uno atado a (photoId, posición, total). */
object Chunker {
    const val CHUNK = 900 * 1024

    fun count(size: Long): Int = maxOf(1L, (size + CHUNK - 1) / CHUNK).toInt()

    /** Un trozo suelto, para no tener el archivo entero en memoria. */
    fun encryptPart(key: ByteArray, photoId: String, i: Int, n: Int, part: ByteArray) = Crypto.encrypt(key, part, "$photoId:$i:$n")
    fun decryptPart(key: ByteArray, photoId: String, i: Int, n: Int, blob: ByteArray) = Crypto.decrypt(key, blob, "$photoId:$i:$n")

    fun encrypt(key: ByteArray, photoId: String, data: ByteArray): List<ByteArray> {
        val n = count(data.size.toLong())
        return (0 until n).map { i ->
            encryptPart(key, photoId, i, n, data.copyOfRange(i * CHUNK, minOf(data.size, (i + 1) * CHUNK)))
        }
    }

    /** Lanza excepción si falta, sobra, cambió de orden o fue alterado algún trozo. */
    fun decrypt(key: ByteArray, photoId: String, chunks: List<ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        chunks.forEachIndexed { i, c -> out.write(decryptPart(key, photoId, i, chunks.size, c)) }
        return out.toByteArray()
    }
}

/** Contenido del QR: `pw1.<coupleId>.<clave en base64url>`. */
object PairingCode {
    fun encode(coupleId: String, key: ByteArray) =
        "pw1.$coupleId.${Base64.getUrlEncoder().withoutPadding().encodeToString(key)}"

    fun decode(text: String?): Pair<String, ByteArray>? {
        val p = text?.trim()?.split('.') ?: return null
        if (p.size != 3 || p[0] != "pw1" || p[1].length < 16) return null
        val key = runCatching { Base64.getUrlDecoder().decode(p[2]) }.getOrNull() ?: return null
        return if (key.size == 32) p[1] to key else null
    }

    fun newCoupleId(): String = ByteArray(16).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
}

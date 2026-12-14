package com.miguel.parejawidget.data

import com.miguel.parejawidget.crypto.Crypto
import org.json.JSONObject
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Copia del emparejamiento, para recuperarlo tras reinstalar. El archivo es `NJB1` + sal(16) + JSON cifrado con
 * AES-256-GCM y una clave sacada de la contraseña (PBKDF2). Sin la contraseña no hay forma de abrirlo.
 */
class Backup(
    val coupleId: String,
    val key: ByteArray,
    /** Con el mismo id el teléfono sigue reconociendo como propio lo que ya había publicado. */
    val deviceId: String,
    val me: Profile,
    val partner: Profile,
    val partnerName: String,
    val avatar: ByteArray?,
) {
    fun seal(password: String, iterations: Int = ITERATIONS): ByteArray {
        val json = JSONObject()
            .put("couple", coupleId).put("key", b64(key)).put("device", deviceId)
            .put("me", me.toJson()).put("partner", partner.toJson()).put("partnerName", partnerName)
        avatar?.let { json.put("avatar", b64(it)) }
        val salt = ByteArray(SALT).also(SecureRandom()::nextBytes)
        return MAGIC + salt + Crypto.encrypt(derive(password, salt, iterations), json.toString().toByteArray(), AAD)
    }

    companion object {
        const val MIN_PASSWORD = 8
        /** Para leer el archivo: una copia real no llega ni de lejos. */
        const val MAX_BYTES = 2 * 1024 * 1024
        private const val ITERATIONS = 600_000
        private const val SALT = 16
        private const val AAD = "backup"
        private val MAGIC = "NJB1".toByteArray()

        fun isBackup(file: ByteArray) =
            file.size > MAGIC.size + SALT && file.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)

        /** `null` si la contraseña no es o el archivo está dañado. */
        fun open(file: ByteArray, password: String, iterations: Int = ITERATIONS): Backup? {
            if (!isBackup(file)) return null
            return runCatching {
                val salt = file.copyOfRange(MAGIC.size, MAGIC.size + SALT)
                val sealed = file.copyOfRange(MAGIC.size + SALT, file.size)
                val o = JSONObject(String(Crypto.decrypt(derive(password, salt, iterations), sealed, AAD)))
                Backup(
                    o.getString("couple"), unb64(o.getString("key")), o.getString("device"),
                    Profile.fromJson(o.optString("me")), Profile.fromJson(o.optString("partner")),
                    o.optString("partnerName"), o.optString("avatar").ifEmpty { null }?.let(::unb64),
                )
            }.getOrNull()
        }

        private fun derive(password: String, salt: ByteArray, iterations: Int): ByteArray =
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(PBEKeySpec(password.toCharArray(), salt, iterations, 256)).encoded

        private fun b64(data: ByteArray) = Base64.getEncoder().encodeToString(data)
        private fun unb64(text: String) = Base64.getDecoder().decode(text)
    }
}

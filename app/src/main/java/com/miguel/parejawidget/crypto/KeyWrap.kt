package com.miguel.parejawidget.crypto

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Envuelve la clave de pareja con una clave AES que vive en Android Keystore y no se puede extraer.
 * La clave de pareja no puede vivir ahí directamente porque hay que volver a mostrarla en el QR.
 */
object KeyWrap {
    private const val PROVIDER = "AndroidKeyStore"
    private const val ALIAS = "pareja_kek"
    private const val NONCE = 12

    private fun existing(): SecretKey? =
        KeyStore.getInstance(PROVIDER).apply { load(null) }.getKey(ALIAS, null) as SecretKey?

    private fun create(): SecretKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
        init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        generateKey()
    }

    @Synchronized
    fun wrap(key: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, existing() ?: create()) // el nonce lo genera el Keystore
        return c.iv + c.doFinal(key)
    }

    @Synchronized
    fun unwrap(blob: ByteArray): ByteArray {
        val kek = checkNotNull(existing()) { "falta la clave del Keystore" }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, kek, GCMParameterSpec(128, blob, 0, NONCE))
        return c.doFinal(blob, NONCE, blob.size - NONCE)
    }
}

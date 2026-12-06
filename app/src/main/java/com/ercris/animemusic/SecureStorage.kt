package com.ercris.animemusic

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Cifrado local AES-256-GCM con clave no exportable almacenada en Android Keystore.
 * El propósito se usa como AAD para impedir intercambiar ciphertexts entre usos.
 */
object SecureStorage {
    private const val KEY_ALIAS = "anime_music_local_aes_v1"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val TAG_BITS = 128
    private const val TOKEN_PREF = "audd_token_encrypted"
    private const val LEGACY_TOKEN_PREF = "audd_token"

    @Synchronized
    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    fun encryptBytes(plain: ByteArray, purpose: String): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        cipher.updateAAD(purpose.toByteArray(Charsets.UTF_8))
        val encrypted = cipher.doFinal(plain)
        return cipher.iv + encrypted
    }

    fun decryptBytes(payload: ByteArray, purpose: String): ByteArray {
        require(payload.size > 12 + 16) { "Contenido cifrado inválido" }
        val iv = payload.copyOfRange(0, 12)
        val ciphertext = payload.copyOfRange(12, payload.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(purpose.toByteArray(Charsets.UTF_8))
        return cipher.doFinal(ciphertext)
    }

    fun encryptString(value: String, purpose: String): String =
        Base64.encodeToString(encryptBytes(value.toByteArray(Charsets.UTF_8), purpose), Base64.NO_WRAP)

    fun decryptString(value: String, purpose: String): String =
        decryptBytes(Base64.decode(value, Base64.NO_WRAP), purpose).toString(Charsets.UTF_8)

    /** Migra automáticamente el token antiguo en texto plano y elimina la clave anterior. */
    fun readToken(prefs: SharedPreferences): String {
        val encrypted = prefs.getString(TOKEN_PREF, null)
        if (!encrypted.isNullOrBlank()) {
            return runCatching { decryptString(encrypted, "audd-token-v1") }.getOrDefault("")
        }

        val legacy = prefs.getString(LEGACY_TOKEN_PREF, null).orEmpty()
        if (legacy.isBlank()) return ""
        return runCatching {
            val protected = encryptString(legacy, "audd-token-v1")
            val migrated = prefs.edit().putString(TOKEN_PREF, protected)
                .remove(LEGACY_TOKEN_PREF).commit()
            if (!migrated) {
                prefs.edit().remove(LEGACY_TOKEN_PREF).commit()
                throw IllegalStateException("No se pudo migrar el token antiguo")
            }
            legacy
        }.getOrDefault("")
    }

    fun writeToken(prefs: SharedPreferences, value: String) {
        if (value.isBlank()) {
            check(prefs.edit().remove(TOKEN_PREF).remove(LEGACY_TOKEN_PREF).commit()) {
                "No se pudo eliminar el token guardado"
            }
            return
        }
        val protected = encryptString(value, "audd-token-v1")
        check(
            prefs.edit().putString(TOKEN_PREF, protected)
                .remove(LEGACY_TOKEN_PREF)
                .commit()
        ) { "No se pudo guardar el token cifrado" }
    }
}

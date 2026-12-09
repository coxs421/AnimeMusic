package com.ercris.animemusic

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.documentfile.provider.DocumentFile
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Persistencia en una carpeta compartida elegida mediante SAF.
 * El token se cifra con AES-GCM y una clave derivada de la contraseña de recuperación.
 * Tras el primer desbloqueo, la clave derivada se protege con Android Keystore para
 * permitir el desbloqueo automático en los siguientes inicios de esta instalación.
 */
class PersistentDataStore(private val context: Context, treeUri: Uri) {
    private val root = DocumentFile.fromTreeUri(context, treeUri)
        ?: throw IllegalArgumentException("No se pudo abrir la carpeta seleccionada.")
    private val devicePrefs = context.getSharedPreferences("audd_device_unlock", Context.MODE_PRIVATE)

    private fun file(name: String, mime: String, create: Boolean = false): DocumentFile? {
        root.findFile(name)?.let { return it }
        return if (create) root.createFile(mime, name) else null
    }

    fun hasToken(): Boolean = file("audd_token.enc", "application/octet-stream")?.exists() == true

    private fun deriveKey(password: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, 150_000, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun readTokenFile(): JSONObject {
        val target = file("audd_token.enc", "application/octet-stream")
            ?: throw IllegalStateException("No existe un token guardado.")
        return context.contentResolver.openInputStream(target.uri)!!.bufferedReader().use {
            JSONObject(it.readText())
        }
    }

    private fun decryptToken(keyBytes: ByteArray): String {
        val json = readTokenFile()
        val iv = Base64.decode(json.getString("iv"), Base64.NO_WRAP)
        val encrypted = Base64.decode(json.getString("ciphertext"), Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(encrypted), Charsets.UTF_8)
    }

    private fun deviceWrappingKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(DEVICE_KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                DEVICE_KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    /** Guarda únicamente una copia cifrada de la clave derivada; nunca la contraseña. */
    private fun rememberKeyOnThisInstallation(keyBytes: ByteArray) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deviceWrappingKey())
        val wrappedKey = cipher.doFinal(keyBytes)
        devicePrefs.edit()
            .putString(PREF_WRAPPED_KEY, Base64.encodeToString(wrappedKey, Base64.NO_WRAP))
            .putString(PREF_WRAPPED_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .apply()
    }

    /**
     * Devuelve el token si la clave local de Android Keystore sigue disponible.
     * Tras desinstalar la app, Android puede eliminar esa clave y se solicitará
     * nuevamente la contraseña de recuperación.
     */
    fun unlockTokenAutomatically(): String? {
        val wrapped = devicePrefs.getString(PREF_WRAPPED_KEY, null) ?: return null
        val ivText = devicePrefs.getString(PREF_WRAPPED_IV, null) ?: return null
        return try {
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val wrappingKey = keyStore.getKey(DEVICE_KEY_ALIAS, null) as? SecretKey
                ?: throw IllegalStateException("La clave local ya no está disponible.")
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                wrappingKey,
                GCMParameterSpec(128, Base64.decode(ivText, Base64.NO_WRAP))
            )
            val keyBytes = cipher.doFinal(Base64.decode(wrapped, Base64.NO_WRAP))
            try {
                decryptToken(keyBytes)
            } finally {
                keyBytes.fill(0)
            }
        } catch (_: Exception) {
            clearRememberedKey()
            null
        }
    }

    fun saveToken(token: String, password: String) {
        require(password.length >= 8) { "La contraseña de recuperación debe tener al menos 8 caracteres." }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val keyBytes = deriveKey(password, salt)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
            val encrypted = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
            val json = JSONObject().put("version", 1)
                .put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                .put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
                .put("ciphertext", Base64.encodeToString(encrypted, Base64.NO_WRAP))
            val target = file("audd_token.enc", "application/octet-stream", true)
                ?: error("No se pudo crear el archivo del token.")
            context.contentResolver.openOutputStream(target.uri, "wt")!!.use {
                it.write(json.toString().toByteArray())
            }
            runCatching { rememberKeyOnThisInstallation(keyBytes) }
        } finally {
            keyBytes.fill(0)
        }
    }

    fun unlockToken(password: String): String {
        val json = readTokenFile()
        val salt = Base64.decode(json.getString("salt"), Base64.NO_WRAP)
        val keyBytes = deriveKey(password, salt)
        return try {
            val value = decryptToken(keyBytes)
            // Si el descifrado tuvo éxito, recordar la clave solo en esta instalación.
            runCatching { rememberKeyOnThisInstallation(keyBytes) }
            value
        } finally {
            keyBytes.fill(0)
        }
    }

    private fun clearRememberedKey() {
        devicePrefs.edit().remove(PREF_WRAPPED_KEY).remove(PREF_WRAPPED_IV).apply()
        runCatching {
            KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(DEVICE_KEY_ALIAS)
        }
    }

    fun loadLibrary(): List<LibraryEntry> {
        val source = file("library.json", "application/json") ?: return emptyList()
        return try {
            val json = context.contentResolver.openInputStream(source.uri)!!.bufferedReader().use { it.readText() }
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                LibraryEntry(
                    songTitle = o.optString("songTitle"),
                    artist = o.optString("artist"),
                    anime = o.optString("anime"),
                    type = o.optString("type"),
                    sequence = if (o.isNull("sequence")) null else o.optInt("sequence"),
                    thumbnail = o.optString("thumbnail").ifBlank { null },
                    savedAt = o.optLong("savedAt")
                )
            }
        } catch (_: Exception) { emptyList() }
    }

    fun saveLibrary(entries: List<LibraryEntry>) {
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(JSONObject().apply {
                put("songTitle", e.songTitle); put("artist", e.artist); put("anime", e.anime)
                put("type", e.type); put("sequence", e.sequence ?: JSONObject.NULL)
                put("thumbnail", e.thumbnail ?: ""); put("savedAt", e.savedAt)
            })
        }
        val target = file("library.json", "application/json", true)
            ?: error("No se pudo crear el archivo de biblioteca.")
        context.contentResolver.openOutputStream(target.uri, "wt")!!.use { it.write(arr.toString().toByteArray()) }
    }

    fun deleteToken() {
        file("audd_token.enc", "application/octet-stream")?.delete()
        clearRememberedKey()
    }

    fun clearAll() {
        file("library.json", "application/json")?.delete()
        deleteToken()
    }

    private companion object {
        const val DEVICE_KEY_ALIAS = "animemusic_audd_token_wrap_v1"
        const val PREF_WRAPPED_KEY = "wrapped_token_key"
        const val PREF_WRAPPED_IV = "wrapped_token_key_iv"
    }
}

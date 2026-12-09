package com.ercris.animemusic

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.documentfile.provider.DocumentFile
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Persistencia en una carpeta compartida SAF.
 * Los tokens nuevos se guardan en texto para recuperarlos tras reinstalar.
 * Los tokens cifrados de versiones anteriores se migran al nuevo formato.
 */
class PersistentDataStore(private val context: Context, treeUri: Uri) {
    private val root = DocumentFile.fromTreeUri(context, treeUri)
        ?: throw IllegalArgumentException("No se pudo abrir la carpeta seleccionada.")
    private val devicePrefs = context.getSharedPreferences("audd_device_unlock", Context.MODE_PRIVATE)

    private fun file(name: String, mime: String, create: Boolean = false): DocumentFile? {
        root.findFile(name)?.let { return it }
        return if (create) root.createFile(mime, name) else null
    }

    private fun plainTokenFile(create: Boolean = false) = file(PLAIN_TOKEN_FILE, "text/plain", create)
    private fun legacyTokenFile() = file(LEGACY_TOKEN_FILE, "application/octet-stream")

    fun hasToken(): Boolean =
        plainTokenFile()?.exists() == true || legacyTokenFile()?.exists() == true

    /** Devuelve el token compartido o migra el formato cifrado antiguo si la clave local existe. */
    fun loadToken(): String? {
        val plain = plainTokenFile()
        if (plain?.exists() == true) {
            return context.contentResolver.openInputStream(plain.uri)?.bufferedReader()?.use {
                it.readText().trim()
            }?.takeIf { it.isNotBlank() }
        }
        if (legacyTokenFile()?.exists() != true) return null
        val restored = unlockTokenAutomatically() ?: return null
        saveToken(restored)
        return restored
    }

    fun saveToken(token: String) {
        val clean = token.trim()
        require(clean.isNotBlank()) { "Ingresa un token de AudD." }
        val target = plainTokenFile(create = true) ?: error("No se pudo crear el archivo del token.")
        context.contentResolver.openOutputStream(target.uri, "wt")!!.use {
            it.write(clean.toByteArray(Charsets.UTF_8))
        }
        legacyTokenFile()?.delete()
        clearRememberedKey()
    }

    private fun readLegacyTokenFile(): JSONObject {
        val target = legacyTokenFile() ?: throw IllegalStateException("No existe un token antiguo guardado.")
        return context.contentResolver.openInputStream(target.uri)!!.bufferedReader().use {
            JSONObject(it.readText())
        }
    }

    private fun deriveLegacyKey(password: String, salt: ByteArray): ByteArray {
        val spec = javax.crypto.spec.PBEKeySpec(password.toCharArray(), salt, 150_000, 256)
        return try {
            javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun decryptLegacyToken(keyBytes: ByteArray): String {
        val json = readLegacyTokenFile()
        val iv = Base64.decode(json.getString("iv"), Base64.NO_WRAP)
        val encrypted = Base64.decode(json.getString("ciphertext"), Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(encrypted), Charsets.UTF_8)
    }

    private fun deviceWrappingKey(): SecretKey? {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return keyStore.getKey(DEVICE_KEY_ALIAS, null) as? SecretKey
    }

    /** Compatibilidad con tokens cifrados en versiones anteriores: usa la clave local recordada. */
    fun unlockTokenAutomatically(): String? {
        val wrapped = devicePrefs.getString(PREF_WRAPPED_KEY, null) ?: return null
        val ivText = devicePrefs.getString(PREF_WRAPPED_IV, null) ?: return null
        return try {
            val wrappingKey = deviceWrappingKey() ?: return null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, wrappingKey,
                GCMParameterSpec(128, Base64.decode(ivText, Base64.NO_WRAP)))
            val keyBytes = cipher.doFinal(Base64.decode(wrapped, Base64.NO_WRAP))
            try { decryptLegacyToken(keyBytes) } finally { keyBytes.fill(0) }
        } catch (_: Exception) {
            null
        }
    }

    /** Desbloquea un token legado y lo migra inmediatamente al formato sin contraseña. */
    fun unlockToken(password: String): String {
        val json = readLegacyTokenFile()
        val salt = Base64.decode(json.getString("salt"), Base64.NO_WRAP)
        val keyBytes = deriveLegacyKey(password, salt)
        val restored = try { decryptLegacyToken(keyBytes) } finally { keyBytes.fill(0) }
        saveToken(restored)
        return restored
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
        context.contentResolver.openOutputStream(target.uri, "wt")!!.use {
            it.write(arr.toString().toByteArray())
        }
    }

    fun deleteToken() {
        plainTokenFile()?.delete()
        legacyTokenFile()?.delete()
        clearRememberedKey()
    }

    fun clearAll() {
        file("library.json", "application/json")?.delete()
        deleteToken()
    }

    private companion object {
        const val PLAIN_TOKEN_FILE = "audd_token.txt"
        const val LEGACY_TOKEN_FILE = "audd_token.enc"
        const val DEVICE_KEY_ALIAS = "animemusic_audd_token_wrap_v1"
        const val PREF_WRAPPED_KEY = "wrapped_token_key"
        const val PREF_WRAPPED_IV = "wrapped_token_key_iv"
    }
}

package com.ercris.animemusic

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import android.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Persistencia en una carpeta compartida elegida explícitamente por el usuario mediante SAF.
 * El token se cifra con AES-GCM y una clave derivada de una contraseña de recuperación.
 * La contraseña no se guarda: debe introducirse de nuevo tras reiniciar o reinstalar la app.
 */
class PersistentDataStore(private val context: Context, treeUri: Uri) {
    private val root = DocumentFile.fromTreeUri(context, treeUri)
        ?: throw IllegalArgumentException("No se pudo abrir la carpeta seleccionada.")

    private fun file(name: String, mime: String, create: Boolean = false): DocumentFile? {
        root.findFile(name)?.let { return it }
        return if (create) root.createFile(mime, name) else null
    }

    fun hasToken(): Boolean = file("audd_token.enc", "application/octet-stream")?.exists() == true

    fun saveToken(token: String, password: String) {
        require(password.length >= 8) { "La contraseña de recuperación debe tener al menos 8 caracteres." }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val spec = PBEKeySpec(password.toCharArray(), salt, 150_000, 256)
        val keyBytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        val json = JSONObject().put("version", 1)
            .put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            .put("ciphertext", Base64.encodeToString(encrypted, Base64.NO_WRAP))
        val target = file("audd_token.enc", "application/octet-stream", true)
            ?: error("No se pudo crear el archivo del token.")
        context.contentResolver.openOutputStream(target.uri, "wt")!!.use { it.write(json.toString().toByteArray()) }
    }

    fun unlockToken(password: String): String {
        val target = file("audd_token.enc", "application/octet-stream")
            ?: throw IllegalStateException("No existe un token guardado.")
        val json = context.contentResolver.openInputStream(target.uri)!!.bufferedReader().use { JSONObject(it.readText()) }
        val salt = Base64.decode(json.getString("salt"), Base64.NO_WRAP)
        val iv = Base64.decode(json.getString("iv"), Base64.NO_WRAP)
        val encrypted = Base64.decode(json.getString("ciphertext"), Base64.NO_WRAP)
        val spec = PBEKeySpec(password.toCharArray(), salt, 150_000, 256)
        val keyBytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(encrypted), Charsets.UTF_8)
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
    }

    fun clearAll() {
        file("library.json", "application/json")?.delete()
        deleteToken()
    }
}

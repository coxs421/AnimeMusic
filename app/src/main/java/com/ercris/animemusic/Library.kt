package com.ercris.animemusic

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Una canción ya analizada, asociada a un opening/ending de un animé. */
data class LibraryEntry(
    val songTitle: String,
    val artist: String,
    val anime: String,
    val type: String,
    val sequence: Int?,
    val thumbnail: String?,
    val savedAt: Long,
    val isFavorite: Boolean = false
) {
    val key get() = "$songTitle|$artist|$anime|$type|$sequence".lowercase()
}

fun kindLabel(type: String, sequence: Int?): String {
    val kind = if (type == "OP") "Opening" else "Ending"
    return sequence?.let { "$kind $it" } ?: kind
}

/**
 * Biblioteca cifrada en almacenamiento privado. El archivo nunca se persiste como JSON
 * legible; AES-GCM usa una clave no exportable de Android Keystore.
 */
class LibraryStore(context: Context) {
    private val encryptedFile = File(context.filesDir, "library.enc")
    private val legacyFile = File(context.filesDir, "library.json")
    private val purpose = "anime-library-v1"

    fun load(): List<LibraryEntry> {
        if (encryptedFile.exists()) {
            val plaintext = SecureStorage.decryptBytes(encryptedFile.readBytes(), purpose)
            val entries = decode(plaintext.toString(Charsets.UTF_8))
            check(!legacyFile.exists() || legacyFile.delete()) {
                "La biblioteca está cifrada, pero no se pudo eliminar la copia antigua sin cifrar"
            }
            return entries
        }

        // Migración de instalaciones anteriores: cifra primero y elimina el JSON antiguo
        // solo después de confirmar que el nuevo archivo cifrado se escribió correctamente.
        if (legacyFile.exists()) {
            val entries = decode(legacyFile.readText(Charsets.UTF_8))
            save(entries)
            check(legacyFile.delete() || !legacyFile.exists()) {
                "No se pudo eliminar la biblioteca antigua sin cifrar"
            }
            return entries
        }
        return emptyList()
    }

    fun save(entries: List<LibraryEntry>) {
        val plaintext = encode(entries).toByteArray(Charsets.UTF_8)
        val encrypted = SecureStorage.encryptBytes(plaintext, purpose)
        val temp = File(encryptedFile.parentFile, "library.enc.tmp")
        temp.writeBytes(encrypted)
        if (!temp.renameTo(encryptedFile)) {
            temp.delete()
            throw IllegalStateException("No se pudo guardar la biblioteca cifrada")
        }
        check(!legacyFile.exists() || legacyFile.delete()) {
            "La biblioteca se cifró, pero no se pudo eliminar el archivo antiguo"
        }
    }

    private fun encode(entries: List<LibraryEntry>): String {
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(JSONObject().apply {
                put("songTitle", e.songTitle)
                put("artist", e.artist)
                put("anime", e.anime)
                put("type", e.type)
                put("sequence", e.sequence ?: JSONObject.NULL)
                put("thumbnail", e.thumbnail ?: "")
                put("savedAt", e.savedAt)
                put("isFavorite", e.isFavorite)
            })
        }
        return arr.toString()
    }

    private fun decode(json: String): List<LibraryEntry> {
        val arr = JSONArray(json)
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            LibraryEntry(
                songTitle = o.optString("songTitle"),
                artist = o.optString("artist"),
                anime = o.optString("anime"),
                type = o.optString("type"),
                sequence = if (o.isNull("sequence")) null else o.optInt("sequence"),
                thumbnail = o.optString("thumbnail").ifBlank { null },
                savedAt = o.optLong("savedAt"),
                isFavorite = o.optBoolean("isFavorite", false)
            )
        }
    }
}

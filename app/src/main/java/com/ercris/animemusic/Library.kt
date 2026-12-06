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
    val savedAt: Long
) {
    val key get() = "$songTitle|$artist|$anime|$type|$sequence".lowercase()
}

fun kindLabel(type: String, sequence: Int?): String {
    val kind = if (type == "OP") "Opening" else "Ending"
    return sequence?.let { "$kind $it" } ?: kind
}

/** Persistencia simple en un archivo JSON dentro del almacenamiento privado de la app. */
class LibraryStore(context: Context) {
    private val file = File(context.filesDir, "library.json")

    fun load(): List<LibraryEntry> {
        if (!file.exists()) return emptyList()
        return try {
            val arr = JSONArray(file.readText())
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
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(entries: List<LibraryEntry>) {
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
            })
        }
        file.writeText(arr.toString())
    }
}

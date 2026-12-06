package com.ercris.animemusic

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

data class ThemeMatch(
    val anime: String,
    val type: String,
    val sequence: Int?,
    val slug: String,
    val thumbnail: String?
)

data class Song(val title: String, val artist: String, val album: String?)

object Api {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .build()

    /** Identifica la canción con AudD. Devuelve null si no hubo coincidencia. */
    fun identify(audio: File, token: String): Song? {
        require(token.isNotBlank()) { "Falta el token de AudD" }
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("api_token", token)
            .addFormDataPart(
                "file", audio.name,
                audio.asRequestBody("application/octet-stream".toMediaType())
            )
            .build()
        val req = Request.Builder().url("https://api.audd.io/").post(body).build()
        client.newCall(req).execute().use { res ->
            val json = JSONObject(res.body?.string() ?: return null)
            if (json.optString("status") != "success") {
                error(json.optJSONObject("error")?.optString("error_message") ?: "Error de AudD")
            }
            val r = json.optJSONObject("result") ?: return null
            return Song(r.optString("title"), r.optString("artist"), r.optString("album").ifBlank { null })
        }
    }

    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** Reintenta hasta 3 veces (esperas de 1 s y 2 s) ante errores 5xx, 429 o fallos de red. */
    private fun executeWithRetry(req: Request, attempts: Int = 3): okhttp3.Response {
        var last: Exception? = null
        for (i in 1..attempts) {
            try {
                val res = client.newCall(req).execute()
                val transient = res.code == 429 || res.code in 500..599
                if (!transient || i == attempts) return res
                res.close()
            } catch (e: java.io.IOException) {
                last = e
                if (i == attempts) throw e
            }
            Thread.sleep(1000L * i)
        }
        throw last ?: java.io.IOException("Sin respuesta")
    }

    /**
     * Busca en AnimeThemes los openings/endings donde se usó la canción (con miniatura del animé).
     * Usa primero la API REST; si falla (p. ej. 503) prueba la API GraphQL. Si ambas fallan,
     * el mensaje de error incluye el detalle de cada una para poder diagnosticar.
     */
    fun findAnimeThemes(song: Song): List<ThemeMatch> {
        return try {
            findViaRest(song)
        } catch (restError: Exception) {
            try {
                findViaGraphql(song)
            } catch (gqlError: Exception) {
                error("REST: ${restError.message}\nGraphQL: ${gqlError.message}")
            }
        }
    }

    private const val UA = "AnimeMusic/0.4 (Android)"

    private fun snippet(res: okhttp3.Response): String =
        (try { res.body?.string() } catch (_: Exception) { null })
            ?.replace(Regex("\\s+"), " ")?.take(160).orEmpty()

    /** Alternativa: API GraphQL de AnimeThemes (la REST está marcada como obsoleta). Solo compara por título. */
    private fun findViaGraphql(song: Song): List<ThemeMatch> {
        val query = "query(\$title: String!) { songPagination(first: 15, filter: { title: { contains: \$title } }) { " +
            "data { title animethemes { type sequence slug anime { name images { link facet } } } } } }"
        val payload = JSONObject().apply {
            put("query", query)
            put("variables", JSONObject().put("title", song.title))
        }.toString()
        val req = Request.Builder().url("https://graphql.animethemes.moe/")
            .header("Accept", "application/json")
            .header("User-Agent", UA)
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()
        executeWithRetry(req).use { res ->
            if (!res.isSuccessful) error("HTTP ${res.code} ${snippet(res)}")
            val json = JSONObject(res.body?.string() ?: return emptyList())
            json.optJSONArray("errors")?.let { errs ->
                error(errs.optJSONObject(0)?.optString("message") ?: "Error GraphQL")
            }
            val data = json.optJSONObject("data")?.optJSONObject("songPagination")?.optJSONArray("data")
                ?: return emptyList()
            val wantedTitle = norm(song.title)
            return (0 until data.length()).map { data.getJSONObject(it) }
                .filter { norm(it.optString("title")) == wantedTitle }
                .flatMap { s ->
                    val themes = s.optJSONArray("animethemes")
                    (0 until (themes?.length() ?: 0)).mapNotNull { i ->
                        val t = themes!!.getJSONObject(i)
                        val animeObj = t.optJSONObject("anime") ?: return@mapNotNull null
                        ThemeMatch(
                            anime = animeObj.optString("name"),
                            type = t.optString("type"),
                            sequence = if (t.isNull("sequence")) null else t.optInt("sequence"),
                            slug = t.optString("slug"),
                            thumbnail = pickThumbnail(animeObj)
                        )
                    }
                }.distinct()
        }
    }

    private fun findViaRest(song: Song): List<ThemeMatch> {
        val url = "https://api.animethemes.moe/song".toHttpUrl().newBuilder()
            .addQueryParameter("q", song.title)
            .addQueryParameter("include", "animethemes.anime.images,artists")
            .addQueryParameter("page[size]", "15")
            .build()
        val req = Request.Builder().url(url)
            .header("Accept", "application/json")
            .header("User-Agent", UA)
            .build()
        executeWithRetry(req).use { res ->
            if (!res.isSuccessful) error("HTTP ${res.code} ${snippet(res)}")
            val songs = JSONObject(res.body?.string() ?: return emptyList()).optJSONArray("songs")
                ?: return emptyList()
            val wantedTitle = norm(song.title)
            val wantedArtist = norm(song.artist)

            val sameTitle = (0 until songs.length()).map { songs.getJSONObject(it) }
                .filter { norm(it.optString("title")) == wantedTitle }

            // Preferimos coincidencia de artista; si ninguna coincide, usamos solo el título.
            val withArtist = sameTitle.filter { s ->
                val arts = s.optJSONArray("artists")
                (0 until (arts?.length() ?: 0)).any {
                    val a = norm(arts!!.getJSONObject(it).optString("name"))
                    a.isNotEmpty() && (wantedArtist.contains(a) || a.contains(wantedArtist))
                }
            }
            val chosen = withArtist.ifEmpty { sameTitle }

            return chosen.flatMap { s ->
                val themes = s.optJSONArray("animethemes")
                (0 until (themes?.length() ?: 0)).mapNotNull { i ->
                    val t = themes!!.getJSONObject(i)
                    val animeObj = t.optJSONObject("anime") ?: return@mapNotNull null
                    ThemeMatch(
                        anime = animeObj.optString("name"),
                        type = t.optString("type"),
                        sequence = if (t.isNull("sequence")) null else t.optInt("sequence"),
                        slug = t.optString("slug"),
                        thumbnail = pickThumbnail(animeObj)
                    )
                }
            }.distinct()
        }
    }

    /** Elige la carátula pequeña del animé; si no existe, la primera imagen disponible. */
    private fun pickThumbnail(anime: JSONObject): String? {
        val imgs = anime.optJSONArray("images") ?: return null
        var first: String? = null
        for (i in 0 until imgs.length()) {
            val img = imgs.getJSONObject(i)
            val link = img.optString("link").ifBlank { null } ?: continue
            if (img.optString("facet") == "Small Cover") return link
            if (first == null) first = link
        }
        return first
    }
}

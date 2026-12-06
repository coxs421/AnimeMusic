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

    /** Reintenta ante errores temporales HTTP o fallos de red. */
    private fun executeWithRetry(req: Request, attempts: Int = 2): okhttp3.Response {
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
     * GraphQL es la fuente principal. REST queda como respaldo si GraphQL falla;
     * una búsqueda GraphQL válida sin coincidencias se considera un resultado vacío.
     */
    fun findAnimeThemes(song: Song): List<ThemeMatch> {
        return try {
            findViaGraphql(song)
        } catch (gqlError: Exception) {
            try {
                findViaRest(song)
            } catch (restError: Exception) {
                error("GraphQL: ${gqlError.message}\nREST: ${restError.message}")
            }
        }
    }

    private const val UA = "AnimeMusic/0.5 (Android)"

    private fun snippet(res: okhttp3.Response): String =
        (try { res.body?.string() } catch (_: Exception) { null })
            ?.replace(Regex("\\s+"), " ")?.take(160).orEmpty()

    /**
     * Esquema verificado en AnimeThemes/animethemes-server:
     * Query.search(search, first, page) -> Search.songs -> Song.
     * Song.title es un objeto SongTitle (romaji/native), no un String.
     */
    private fun findViaGraphql(song: Song): List<ThemeMatch> {
        val query = """
            query SearchSongThemes(${'$'}search: String!) {
              search(search: ${'$'}search, first: 20) {
                songs {
                  title { romaji native }
                  performances {
                    artist { name { main } }
                  }
                  animethemes {
                    type
                    sequence
                    slug
                    anime {
                      title { romaji }
                      images { link facet }
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject().apply {
            put("query", query)
            put("variables", JSONObject().put("search", song.title))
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
                if (errs.length() > 0) {
                    error(errs.optJSONObject(0)?.optString("message") ?: "Error GraphQL")
                }
            }

            val songs = json.optJSONObject("data")?.optJSONObject("search")?.optJSONArray("songs")
                ?: return emptyList()
            val wantedTitle = norm(song.title)
            val wantedArtist = norm(song.artist)

            val matchingSongs = (0 until songs.length()).map { songs.getJSONObject(it) }
                .filter { item ->
                    val title = item.optJSONObject("title")
                    val romaji = title?.optString("romaji").orEmpty()
                    val native = title?.optString("native").orEmpty()
                    norm(romaji) == wantedTitle || norm(native) == wantedTitle
                }

            val withArtist = matchingSongs.filter { item ->
                val performances = item.optJSONArray("performances") ?: return@filter false
                (0 until performances.length()).any { index ->
                    val artist = performances.optJSONObject(index)
                        ?.optJSONObject("artist")?.optJSONObject("name")
                        ?.optString("main").orEmpty()
                    val candidate = norm(artist)
                    candidate.isNotEmpty() && wantedArtist.isNotEmpty() &&
                        (candidate == wantedArtist ||
                            candidate.contains(wantedArtist) || wantedArtist.contains(candidate))
                }
            }
            val chosen = withArtist.ifEmpty { matchingSongs }

            return chosen.flatMap { item ->
                val themes = item.optJSONArray("animethemes") ?: return@flatMap emptyList()
                (0 until themes.length()).mapNotNull { index ->
                    val theme = themes.optJSONObject(index) ?: return@mapNotNull null
                    val anime = theme.optJSONObject("anime") ?: return@mapNotNull null
                    val animeTitle = anime.optJSONObject("title")?.optString("romaji").orEmpty()
                    if (animeTitle.isBlank()) return@mapNotNull null
                    ThemeMatch(
                        anime = animeTitle,
                        type = theme.optString("type"),
                        sequence = if (theme.isNull("sequence")) null else theme.optInt("sequence"),
                        slug = theme.optString("slug"),
                        thumbnail = pickThumbnail(anime)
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
        executeWithRetry(req, attempts = 2).use { res ->
            if (!res.isSuccessful) error("HTTP ${res.code} ${snippet(res)}")
            val songs = JSONObject(res.body?.string() ?: return emptyList()).optJSONArray("songs")
                ?: return emptyList()
            val wantedTitle = norm(song.title)
            val wantedArtist = norm(song.artist)

            val sameTitle = (0 until songs.length()).map { songs.getJSONObject(it) }
                .filter { norm(it.optString("title")) == wantedTitle }

            val withArtist = sameTitle.filter { s ->
                val arts = s.optJSONArray("artists")
                wantedArtist.isNotEmpty() && (0 until (arts?.length() ?: 0)).any {
                    val a = norm(arts!!.getJSONObject(it).optString("name"))
                    a.isNotEmpty() && (wantedArtist == a || wantedArtist.contains(a) || a.contains(wantedArtist))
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
 }search: String!) {
              search(search: $search, first: 20) {
                songs {
                  title { romaji native }
                  performances {
                    artist { name { main } }
                  }
                  animethemes {
                    type
                    sequence
                    slug
                    anime {
                      title { romaji }
                      images { link facet }
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject().apply {
            put("query", query)
            put("variables", JSONObject().put("search", song.title))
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
                if (errs.length() > 0) {
                    error(errs.optJSONObject(0)?.optString("message") ?: "Error GraphQL")
                }
            }

            val songs = json.optJSONObject("data")?.optJSONObject("search")?.optJSONArray("songs")
                ?: return emptyList()
            val wantedTitle = norm(song.title)
            val wantedArtist = norm(song.artist)

            val matchingSongs = (0 until songs.length()).map { songs.getJSONObject(it) }
                .filter { item ->
                    val title = item.optJSONObject("title")
                    val romaji = title?.optString("romaji").orEmpty()
                    val native = title?.optString("native").orEmpty()
                    norm(romaji) == wantedTitle || norm(native) == wantedTitle
                }

            val withArtist = matchingSongs.filter { item ->
                val performances = item.optJSONArray("performances") ?: return@filter false
                (0 until performances.length()).any { index ->
                    val artist = performances.optJSONObject(index)
                        ?.optJSONObject("artist")?.optJSONObject("name")
                        ?.optString("main").orEmpty()
                    val candidate = norm(artist)
                    candidate.isNotEmpty() && wantedArtist.isNotEmpty() &&
                        (candidate == wantedArtist ||
                            candidate.contains(wantedArtist) || wantedArtist.contains(candidate))
                }
            }
            val chosen = withArtist.ifEmpty { matchingSongs }

            return chosen.flatMap { item ->
                val themes = item.optJSONArray("animethemes") ?: return@flatMap emptyList()
                (0 until themes.length()).mapNotNull { index ->
                    val theme = themes.optJSONObject(index) ?: return@mapNotNull null
                    val anime = theme.optJSONObject("anime") ?: return@mapNotNull null
                    val animeTitle = anime.optJSONObject("title")?.optString("romaji").orEmpty()
                    if (animeTitle.isBlank()) return@mapNotNull null
                    ThemeMatch(
                        anime = animeTitle,
                        type = theme.optString("type"),
                        sequence = if (theme.isNull("sequence")) null else theme.optInt("sequence"),
                        slug = theme.optString("slug"),
                        thumbnail = pickThumbnail(anime)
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
        executeWithRetry(req, attempts = 2).use { res ->
            if (!res.isSuccessful) error("HTTP ${res.code} ${snippet(res)}")
            val songs = JSONObject(res.body?.string() ?: return emptyList()).optJSONArray("songs")
                ?: return emptyList()
            val wantedTitle = norm(song.title)
            val wantedArtist = norm(song.artist)

            val sameTitle = (0 until songs.length()).map { songs.getJSONObject(it) }
                .filter { norm(it.optString("title")) == wantedTitle }

            val withArtist = sameTitle.filter { s ->
                val arts = s.optJSONArray("artists")
                wantedArtist.isNotEmpty() && (0 until (arts?.length() ?: 0)).any {
                    val a = norm(arts!!.getJSONObject(it).optString("name"))
                    a.isNotEmpty() && (wantedArtist == a || wantedArtist.contains(a) || a.contains(wantedArtist))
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
 }search, first: 20) {
                songs {
                  title { romaji native }
                  performances {
                    artist { name { main } }
                  }
                  animethemes {
                    type
                    sequence
                    slug
                    anime {
                      title { romaji }
                      images { link facet }
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject().apply {
            put("query", query)
            put("variables", JSONObject().put("search", song.title))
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
                if (errs.length() > 0) {
                    error(errs.optJSONObject(0)?.optString("message") ?: "Error GraphQL")
                }
            }

            val songs = json.optJSONObject("data")?.optJSONObject("search")?.optJSONArray("songs")
                ?: return emptyList()
            val wantedTitle = norm(song.title)
            val wantedArtist = norm(song.artist)

            val matchingSongs = (0 until songs.length()).map { songs.getJSONObject(it) }
                .filter { item ->
                    val title = item.optJSONObject("title")
                    val romaji = title?.optString("romaji").orEmpty()
                    val native = title?.optString("native").orEmpty()
                    norm(romaji) == wantedTitle || norm(native) == wantedTitle
                }

            val withArtist = matchingSongs.filter { item ->
                val performances = item.optJSONArray("performances") ?: return@filter false
                (0 until performances.length()).any { index ->
                    val artist = performances.optJSONObject(index)
                        ?.optJSONObject("artist")?.optJSONObject("name")
                        ?.optString("main").orEmpty()
                    val candidate = norm(artist)
                    candidate.isNotEmpty() && wantedArtist.isNotEmpty() &&
                        (candidate == wantedArtist ||
                            candidate.contains(wantedArtist) || wantedArtist.contains(candidate))
                }
            }
            val chosen = withArtist.ifEmpty { matchingSongs }

            return chosen.flatMap { item ->
                val themes = item.optJSONArray("animethemes") ?: return@flatMap emptyList()
                (0 until themes.length()).mapNotNull { index ->
                    val theme = themes.optJSONObject(index) ?: return@mapNotNull null
                    val anime = theme.optJSONObject("anime") ?: return@mapNotNull null
                    val animeTitle = anime.optJSONObject("title")?.optString("romaji").orEmpty()
                    if (animeTitle.isBlank()) return@mapNotNull null
                    ThemeMatch(
                        anime = animeTitle,
                        type = theme.optString("type"),
                        sequence = if (theme.isNull("sequence")) null else theme.optInt("sequence"),
                        slug = theme.optString("slug"),
                        thumbnail = pickThumbnail(anime)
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
        executeWithRetry(req, attempts = 2).use { res ->
            if (!res.isSuccessful) error("HTTP ${res.code} ${snippet(res)}")
            val songs = JSONObject(res.body?.string() ?: return emptyList()).optJSONArray("songs")
                ?: return emptyList()
            val wantedTitle = norm(song.title)
            val wantedArtist = norm(song.artist)

            val sameTitle = (0 until songs.length()).map { songs.getJSONObject(it) }
                .filter { norm(it.optString("title")) == wantedTitle }

            val withArtist = sameTitle.filter { s ->
                val arts = s.optJSONArray("artists")
                wantedArtist.isNotEmpty() && (0 until (arts?.length() ?: 0)).any {
                    val a = norm(arts!!.getJSONObject(it).optString("name"))
                    a.isNotEmpty() && (wantedArtist == a || wantedArtist.contains(a) || a.contains(wantedArtist))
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
 }search: String!) {
              search(search: $search, first: 20) {
                songs {
                  title { romaji native }
                  performances {
                    artist { name { main } }
                  }
                  animethemes {
                    type
                    sequence
                    slug
                    anime {
                      title { romaji }
                      images { link facet }
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject().apply {
            put("query", query)
            put("variables", JSONObject().put("search", song.title))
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
                if (errs.length() > 0) {
                    error(errs.optJSONObject(0)?.optString("message") ?: "Error GraphQL")
                }
            }

            val songs = json.optJSONObject("data")?.optJSONObject("search")?.optJSONArray("songs")
                ?: return emptyList()
            val wantedTitle = norm(song.title)
            val wantedArtist = norm(song.artist)

            val matchingSongs = (0 until songs.length()).map { songs.getJSONObject(it) }
                .filter { item ->
                    val title = item.optJSONObject("title")
                    val romaji = title?.optString("romaji").orEmpty()
                    val native = title?.optString("native").orEmpty()
                    norm(romaji) == wantedTitle || norm(native) == wantedTitle
                }

            val withArtist = matchingSongs.filter { item ->
                val performances = item.optJSONArray("performances") ?: return@filter false
                (0 until performances.length()).any { index ->
                    val artist = performances.optJSONObject(index)
                        ?.optJSONObject("artist")?.optJSONObject("name")
                        ?.optString("main").orEmpty()
                    val candidate = norm(artist)
                    candidate.isNotEmpty() && wantedArtist.isNotEmpty() &&
                        (candidate == wantedArtist ||
                            candidate.contains(wantedArtist) || wantedArtist.contains(candidate))
                }
            }
            val chosen = withArtist.ifEmpty { matchingSongs }

            return chosen.flatMap { item ->
                val themes = item.optJSONArray("animethemes") ?: return@flatMap emptyList()
                (0 until themes.length()).mapNotNull { index ->
                    val theme = themes.optJSONObject(index) ?: return@mapNotNull null
                    val anime = theme.optJSONObject("anime") ?: return@mapNotNull null
                    val animeTitle = anime.optJSONObject("title")?.optString("romaji").orEmpty()
                    if (animeTitle.isBlank()) return@mapNotNull null
                    ThemeMatch(
                        anime = animeTitle,
                        type = theme.optString("type"),
                        sequence = if (theme.isNull("sequence")) null else theme.optInt("sequence"),
                        slug = theme.optString("slug"),
                        thumbnail = pickThumbnail(anime)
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
        executeWithRetry(req, attempts = 2).use { res ->
            if (!res.isSuccessful) error("HTTP ${res.code} ${snippet(res)}")
            val songs = JSONObject(res.body?.string() ?: return emptyList()).optJSONArray("songs")
                ?: return emptyList()
            val wantedTitle = norm(song.title)
            val wantedArtist = norm(song.artist)

            val sameTitle = (0 until songs.length()).map { songs.getJSONObject(it) }
                .filter { norm(it.optString("title")) == wantedTitle }

            val withArtist = sameTitle.filter { s ->
                val arts = s.optJSONArray("artists")
                wantedArtist.isNotEmpty() && (0 until (arts?.length() ?: 0)).any {
                    val a = norm(arts!!.getJSONObject(it).optString("name"))
                    a.isNotEmpty() && (wantedArtist == a || wantedArtist.contains(a) || a.contains(wantedArtist))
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

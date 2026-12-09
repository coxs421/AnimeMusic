package com.ercris.animemusic

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class ThemeMatch(
    val anime: String,
    val type: String,
    val sequence: Int?,
    val slug: String,
    val thumbnail: String?,
    val songTitle: String? = null,
    val artistFallback: Boolean = false
)

data class Song(val title: String, val artist: String, val album: String?)

object AnimeThemesApi {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .build()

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
        val queries = listOf(song.title, SongTitleMatcher.baseTitle(song.title)).distinct()
        for (queryTitle in queries) {
            val matches = findViaGraphqlQuery(song, queryTitle)
            if (matches.isNotEmpty()) return matches
        }
        return emptyList()
    }

    private fun findViaGraphqlQuery(song: Song, queryTitle: String): List<ThemeMatch> {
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
                      images(first: 10) { nodes { link facet } }
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject().apply {
            put("query", query)
            put("variables", JSONObject().put("search", queryTitle))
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
            val scoredSongs = (0 until songs.length()).mapNotNull { index ->
                val item = songs.optJSONObject(index) ?: return@mapNotNull null
                val title = item.optJSONObject("title")
                val romaji = title?.optString("romaji").orEmpty()
                val native = title?.optString("native").orEmpty()
                val performances = item.optJSONArray("performances")
                val artists = (0 until (performances?.length() ?: 0)).mapNotNull { p ->
                    performances?.optJSONObject(p)?.optJSONObject("artist")
                        ?.optJSONObject("name")?.optString("main")?.takeIf { it.isNotBlank() }
                }
                val romajiScore = SongTitleMatcher.matchScore(song.title, song.artist, romaji, artists)
                    ?: if (SongTitleMatcher.isExactTitleWithoutArtist(song.title, romaji, artists)) 3 else 0
                val nativeScore = SongTitleMatcher.matchScore(song.title, song.artist, native, artists)
                    ?: if (SongTitleMatcher.isExactTitleWithoutArtist(song.title, native, artists)) 3 else 0
                val score = maxOf(romajiScore, nativeScore)
                if (score == 0) null else Triple(item, score, if (romajiScore >= nativeScore) romaji else native)
            }
            val bestScore = scoredSongs.maxOfOrNull { it.second } ?: return emptyList()
            val bestCandidates = scoredSongs.filter { it.second == bestScore }
            val withArtist = bestCandidates.filter { candidate ->
                val performances = candidate.first.optJSONArray("performances")
                val artists = (0 until (performances?.length() ?: 0)).mapNotNull { p ->
                    performances?.optJSONObject(p)?.optJSONObject("artist")
                        ?.optJSONObject("name")?.optString("main")?.takeIf { it.isNotBlank() }
                }
                SongTitleMatcher.artistMatches(song.artist, artists)
            }
            val withoutArtistExact = bestCandidates.filter { candidate ->
                val performances = candidate.first.optJSONArray("performances")
                val artists = (0 until (performances?.length() ?: 0)).mapNotNull { p ->
                    performances?.optJSONObject(p)?.optJSONObject("artist")
                        ?.optJSONObject("name")?.optString("main")?.takeIf { it.isNotBlank() }
                }
                SongTitleMatcher.isExactTitleWithoutArtist(song.title, candidate.third, artists)
            }
            // Priorizar siempre créditos compatibles. Solo si no existe ninguno se toma
            // la primera entrada sin artista cuyo título normalizado sea exactamente igual.
            val chosen = if (withArtist.isNotEmpty()) withArtist else withoutArtistExact.take(1)

            return chosen.flatMap { (item, _, matchedTitle) ->
                val performances = item.optJSONArray("performances")
                val hasArtist = (0 until (performances?.length() ?: 0)).any { p ->
                    !performances?.optJSONObject(p)?.optJSONObject("artist")
                        ?.optJSONObject("name")?.optString("main").isNullOrBlank()
                }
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
                        thumbnail = pickThumbnail(anime),
                        songTitle = matchedTitle.ifBlank { song.title },
                        artistFallback = !hasArtist
                    )
                }
            }.distinct()
        }
    }

    private fun findViaRest(song: Song): List<ThemeMatch> {
        val queries = listOf(song.title, SongTitleMatcher.baseTitle(song.title)).distinct()
        for (queryTitle in queries) {
            val matches = findViaRestQuery(song, queryTitle)
            if (matches.isNotEmpty()) return matches
        }
        return emptyList()
    }

    private fun findViaRestQuery(song: Song, queryTitle: String): List<ThemeMatch> {
        val url = "https://api.animethemes.moe/song".toHttpUrl().newBuilder()
            .addQueryParameter("q", queryTitle)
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
            val scoredSongs = (0 until songs.length()).mapNotNull { index ->
                val item = songs.optJSONObject(index) ?: return@mapNotNull null
                val title = item.optString("title")
                val artistsJson = item.optJSONArray("artists")
                val artists = (0 until (artistsJson?.length() ?: 0)).mapNotNull { i ->
                    artistsJson?.optJSONObject(i)?.optString("name")?.takeIf { it.isNotBlank() }
                }
                val score = SongTitleMatcher.matchScore(song.title, song.artist, title, artists)
                    ?: if (SongTitleMatcher.isExactTitleWithoutArtist(song.title, title, artists)) 3 else 0
                if (score == 0) null else Triple(item, score, title)
            }
            val bestScore = scoredSongs.maxOfOrNull { it.second } ?: return emptyList()
            val bestCandidates = scoredSongs.filter { it.second == bestScore }
            val withArtist = bestCandidates.filter { candidate ->
                val artistsJson = candidate.first.optJSONArray("artists")
                val artists = (0 until (artistsJson?.length() ?: 0)).mapNotNull { i ->
                    artistsJson?.optJSONObject(i)?.optString("name")?.takeIf { it.isNotBlank() }
                }
                SongTitleMatcher.artistMatches(song.artist, artists)
            }
            val withoutArtistExact = bestCandidates.filter { candidate ->
                val artistsJson = candidate.first.optJSONArray("artists")
                val artists = (0 until (artistsJson?.length() ?: 0)).mapNotNull { i ->
                    artistsJson?.optJSONObject(i)?.optString("name")?.takeIf { it.isNotBlank() }
                }
                SongTitleMatcher.isExactTitleWithoutArtist(song.title, candidate.third, artists)
            }
            val chosen = if (withArtist.isNotEmpty()) withArtist else withoutArtistExact.take(1)

            return chosen.flatMap { (s, _, matchedTitle) ->
                val artistsJson = s.optJSONArray("artists")
                val hasArtist = (0 until (artistsJson?.length() ?: 0)).any { i ->
                    !artistsJson?.optJSONObject(i)?.optString("name").isNullOrBlank()
                }
                val themes = s.optJSONArray("animethemes")
                (0 until (themes?.length() ?: 0)).mapNotNull { i ->
                    val t = themes!!.getJSONObject(i)
                    val animeObj = t.optJSONObject("anime") ?: return@mapNotNull null
                    ThemeMatch(
                        anime = animeObj.optString("name"),
                        type = t.optString("type"),
                        sequence = if (t.isNull("sequence")) null else t.optInt("sequence"),
                        slug = t.optString("slug"),
                        thumbnail = pickThumbnail(animeObj),
                        songTitle = matchedTitle.ifBlank { song.title },
                        artistFallback = !hasArtist
                    )
                }
            }.distinct()
        }
    }

    /** Elige la carátula pequeña del animé; si no existe, la primera imagen disponible. */
    private fun pickThumbnail(anime: JSONObject): String? {
        val imagesValue = anime.opt("images") ?: return null

        // GraphQL devuelve ImageConnection; REST antiguo devuelve un array.
        val images = when (imagesValue) {
            is org.json.JSONArray -> imagesValue
            is JSONObject -> {
                val nodes = imagesValue.optJSONArray("nodes")
                if (nodes != null) {
                    nodes
                } else {
                    val edges = imagesValue.optJSONArray("edges") ?: return null
                    org.json.JSONArray().apply {
                        for (i in 0 until edges.length()) {
                            edges.optJSONObject(i)?.optJSONObject("node")?.let(::put)
                        }
                    }
                }
            }
            else -> return null
        }

        var first: String? = null
        for (i in 0 until images.length()) {
            val image = images.optJSONObject(i) ?: continue
            val link = image.optString("link").ifBlank { null } ?: continue
            if (image.optString("facet") == "SMALL_COVER" ||
                image.optString("facet") == "Small Cover"
            ) return link
            if (first == null) first = link
        }
        return first
    }
}

package com.ercris.animemusic

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.TimeUnit

data class WatchRegion(val code: String, val label: String)

data class AnimeAvailability(
    val providers: List<String>,
    val sourceUrl: String?
)

object AnimeStreamingAvailability {
    val regions = listOf(
        WatchRegion("CL", "Chile"),
        WatchRegion("AR", "Argentina"),
        WatchRegion("BR", "Brasil"),
        WatchRegion("CO", "Colombia"),
        WatchRegion("MX", "México"),
        WatchRegion("PE", "Perú"),
        WatchRegion("ES", "España"),
        WatchRegion("US", "Estados Unidos")
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    /**
     * Consulta TMDB para localizar la serie por su título y obtener sus proveedores regionales.
     * Los proveedores se alimentan de datos de disponibilidad de JustWatch.
     */
    fun findProviders(animeTitle: String, apiKey: String, region: String): AnimeAvailability {
        require(apiKey.isNotBlank()) { "Falta la clave API de TMDB." }
        require(animeTitle.isNotBlank()) { "Falta el título del anime." }

        val searchUrl = "https://api.themoviedb.org/3/search/tv".toHttpUrl().newBuilder()
            .addQueryParameter("api_key", apiKey)
            .addQueryParameter("query", animeTitle)
            .addQueryParameter("language", "es-CL")
            .addQueryParameter("page", "1")
            .build()
        val searchJson = getJson(searchUrl.toString())
        val tvId = findExactTvId(searchJson, animeTitle)
            ?: return AnimeAvailability(emptyList(), null)

        val providersUrl = "https://api.themoviedb.org/3/tv/" + tvId + "/watch/providers"
        val providersJson = getJson(
            providersUrl.toHttpUrl().newBuilder()
                .addQueryParameter("api_key", apiKey)
                .build()
                .toString()
        )
        val regionData = providersJson.optJSONObject("results")?.optJSONObject(region)
            ?: return AnimeAvailability(emptyList(), null)

        val names = extractProviders(regionData)
        return AnimeAvailability(
            providers = names,
            sourceUrl = regionData.optString("link").takeIf { it.isNotBlank() }
        )
    }

    private fun getJson(url: String): JSONObject {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "AnimeMusic/0.57 (Android)")
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("TMDB respondió HTTP " + response.code)
            }
            return JSONObject(body)
        }
    }

    internal fun findExactTvId(searchJson: JSONObject, requestedTitle: String): Int? {
        val results = searchJson.optJSONArray("results") ?: return null
        val requested = normalizeTitle(requestedTitle)
        if (requested.isBlank()) return null

        for (index in 0 until results.length()) {
            val item = results.optJSONObject(index) ?: continue
            val names = listOf(
                item.optString("name"),
                item.optString("original_name")
            )
            if (names.any { normalizeTitle(it) == requested }) {
                val id = item.optInt("id")
                if (id > 0) return id
            }
        }
        return null
    }

    /**
     * Solo considera streaming incluido, gratuito o con anuncios.
     * Alquiler y compra no se presentan como plataformas de streaming.
     */
    internal fun extractProviders(regionData: JSONObject): List<String> {
        val categories = listOf("flatrate", "free", "ads")
        val names = LinkedHashMap<String, String>()
        categories.forEach { category ->
            val providers: JSONArray = regionData.optJSONArray(category) ?: return@forEach
            for (index in 0 until providers.length()) {
                val name = providers.optJSONObject(index)?.optString("provider_name")
                    ?.trim().orEmpty()
                if (name.isNotBlank()) {
                    if (!names.containsKey(normalizeTitle(name))) names[normalizeTitle(name)] = name
                }
            }
        }
        return names.values.toList()
    }

    internal fun normalizeTitle(value: String): String {
        val compatible = Normalizer.normalize(
            value.replace('×', 'x').replace('＊', '*'),
            Normalizer.Form.NFKC
        )
        return compatible.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }
    }
}

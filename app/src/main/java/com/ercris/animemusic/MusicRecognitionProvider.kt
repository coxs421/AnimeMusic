package com.ercris.animemusic

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Contrato independiente para motores de reconocimiento musical.
 * Las implementaciones reciben un archivo de audio y devuelven metadatos normalizados.
 */
interface MusicRecognitionProvider {
    val id: String
    val displayName: String
    fun isConfigured(): Boolean
    fun identify(audio: File): Song?
}

/** Implementación actual basada en AudD. Las credenciales se obtienen del almacenamiento local. */
class AudDRecognitionProvider(
    private val tokenProvider: () -> String
) : MusicRecognitionProvider {
    override val id: String = "audd"
    override val displayName: String = "AudD"

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .build()

    override fun isConfigured(): Boolean = tokenProvider().isNotBlank()

    override fun identify(audio: File): Song? {
        val token = tokenProvider().trim()
        require(token.isNotBlank()) { "Falta el token de AudD" }

        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("api_token", token)
            .addFormDataPart(
                "file", audio.name,
                audio.asRequestBody("application/octet-stream".toMediaType())
            )
            .build()
        val request = Request.Builder()
            .url("https://api.audd.io/")
            .post(body)
            .build()

        client.newCall(request).execute().use { response ->
            val json = JSONObject(response.body?.string() ?: return null)
            if (json.optString("status") != "success") {
                error(json.optJSONObject("error")?.optString("error_message") ?: "Error de AudD")
            }
            val result = json.optJSONObject("result") ?: return null
            return Song(
                title = result.optString("title"),
                artist = result.optString("artist"),
                album = result.optString("album").ifBlank { null }
            )
        }
    }
}

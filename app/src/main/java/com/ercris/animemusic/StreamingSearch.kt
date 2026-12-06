package com.ercris.animemusic

import java.text.Normalizer
import java.util.Locale

/**
 * Genera consultas de respaldo para buscadores externos.
 *
 * No modifica los metadatos originales. En títulos japoneses conserva los kanji
 * y aprovecha las palabras latinas que ya estén presentes (por ejemplo, 零-zero- -> zero).
 * La conversión ICU se limita a hiragana/katakana: no se transliteran kanji aislados
 * porque su lectura depende del contexto y una conversión genérica puede ser incorrecta.
 */
data class StreamingSearchVariant(
    val label: String,
    val query: String
)

object StreamingSearch {

    fun buildVariants(
        songTitle: String,
        artist: String,
        animeTitle: String? = null
    ): List<StreamingSearchVariant> {
        val title = normalizeSpacing(Normalizer.normalize(songTitle, Normalizer.Form.NFKC))
        val artistName = normalizeSpacing(Normalizer.normalize(artist, Normalizer.Form.NFKC))
        val anime = animeTitle
            ?.let { normalizeSpacing(Normalizer.normalize(it, Normalizer.Form.NFKC)) }
            .orEmpty()

        if (title.isBlank() || artistName.isBlank()) {
            val fallback = listOf(title, artistName, anime).filter { it.isNotBlank() }.joinToString(" ")
            return listOf(StreamingSearchVariant("Búsqueda original", fallback))
        }

        val variants = linkedMapOf<String, StreamingSearchVariant>()

        fun add(label: String, titleVariant: String, includeAnime: Boolean = false) {
            val parts = listOf(titleVariant, artistName)
                .plus(if (includeAnime && anime.isNotBlank()) listOf(anime) else emptyList())
                .filter { it.isNotBlank() }
            val query = normalizeSpacing(parts.joinToString(" "))
            val key = query.lowercase(Locale.ROOT)
            if (query.isNotBlank() && key !in variants) {
                variants[key] = StreamingSearchVariant(label, query)
            }
        }

        // El orden es intencional: primero precisión literal; después, variantes de respaldo.\n        // 1. Consulta literal: nunca se descarta la escritura original.
        add("Título original + artista", title)

        // 2. El anime sirve como término adicional para reducir homónimos.
        add("Original + artista + anime", title, includeAnime = true)

        // 3. Normaliza signos y separadores sin eliminar caracteres japoneses.
        val punctuationNormalized = normalizeSpacing(
            title.replace(Regex("[\\p{P}\\p{S}]+"), " ")
        )
        if (punctuationNormalized != title) {
            add("Título normalizado + artista", punctuationNormalized)
            add("Normalizado + artista + anime", punctuationNormalized, includeAnime = true)
        }

        // 4. Extrae las palabras latinas ya presentes en el título.
        // Ejemplo: "零-zero-" produce "zero"; no intenta adivinar la lectura del kanji 零.
        val latinWords = Regex("[A-Za-z0-9]+")
            .findAll(title)
            .map { it.value }
            .distinctBy { it.lowercase(Locale.ROOT) }
            .joinToString(" ")

        if (latinWords.isNotBlank() && !latinWords.equals(title, ignoreCase = true)) {
            add("Palabras latinas del título + artista", latinWords)
            add("Palabras latinas + artista + anime", latinWords, includeAnime = true)
        }

        // 5. Para títulos con kana, ICU puede aportar una variante fonética.
        // Los kanji permanecen intactos; la API ICU está disponible desde Android 10.
        val kanaLatin = transliterateKanaOnly(title)
        if (kanaLatin.isNotBlank() && !kanaLatin.equals(title, ignoreCase = true)) {
            add("Kana romanizado + artista", kanaLatin)
            add("Kana romanizado + artista + anime", kanaLatin, includeAnime = true)
        }

        // 6. Algunos catálogos responden mejor cuando el artista aparece primero.
        add("Artista + título original", "$artistName $title")

        return variants.values.toList()
    }

    private fun normalizeSpacing(value: String): String =
        value.trim().replace(Regex("\\s+"), " ")

    private fun transliterateKanaOnly(value: String): String {
        if (android.os.Build.VERSION.SDK_INT < 29) return value

        val kanaPattern = Regex("[\\u3040-\\u309F\\u30A0-\\u30FF\\u31F0-\\u31FFー]+")
        val hiraganaToLatin = runCatching {
            android.icu.text.Transliterator.getInstance("Hiragana-Latin")
        }.getOrNull()
        val katakanaToLatin = runCatching {
            android.icu.text.Transliterator.getInstance("Katakana-Latin")
        }.getOrNull()

        if (hiraganaToLatin == null && katakanaToLatin == null) return value

        return kanaPattern.replace(value) { match ->
            var converted = match.value
            converted = hiraganaToLatin?.transliterate(converted) ?: converted
            converted = katakanaToLatin?.transliterate(converted) ?: converted
            converted
        }
    }
}

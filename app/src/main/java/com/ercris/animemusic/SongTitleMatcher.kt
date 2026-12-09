package com.ercris.animemusic

import java.text.Normalizer
import java.util.Locale

/**
 * Comparación conservadora de títulos AudD/AnimeThemes.
 * 3 = título exacto; 2 = título base sin etiqueta de versión;
 * 1 = similitud por palabras. Este comparador siempre exige artista acreditado;
 * la excepción de título exacto sin artista se evalúa por separado.
 */
internal object SongTitleMatcher {
    private val versionTag = Regex(
        """(?i)\s*[\(\[\{（【]\s*(?:instrumental|inst\.?|tv\s*size|tv\s*ver(?:sion)?|short\s*ver(?:sion)?|full\s*ver(?:sion)?|off\s*vocal|karaoke|original\s*soundtrack|ost\s*version)\s*[\)\]\}）】]\s*$"""
    )
    // AudD puede añadir el año entre corchetes al final del título: "HIGHSCHOOL OF THE DEAD[2021]".
    // Se limita a años plausibles para no eliminar números que formen parte del nombre de una canción.
    private val trailingYearTag = Regex(
        """\s*[\(\[\{（【]\s*(?:19|20)\d{2}\s*[\)\]\}）】]\s*$"""
    )
    private val trailingFeature = Regex("""(?i)\s+(?:feat\.?|ft\.?)\s+.+$""")
    private val unbracketedVersion = Regex(
        """(?i)(?:\s*[-–—]\s*|\s+)(?:instrumental|inst\.?|tv\s*size|tv\s*ver(?:sion)?|short\s*ver(?:sion)?|full\s*ver(?:sion)?|off\s*vocal|karaoke)\s*$"""
    )
    private val tokenSplit = Regex("[^\\p{L}\\p{N}]+")

    fun normalize(value: String): String {
        val compatible = Normalizer.normalize(value, Normalizer.Form.NFKC)
        val decomposed = Normalizer.normalize(compatible, Normalizer.Form.NFD)
        return decomposed
            .filterNot { Character.getType(it) == Character.NON_SPACING_MARK.toInt() ||
                Character.getType(it) == Character.COMBINING_SPACING_MARK.toInt() ||
                Character.getType(it) == Character.ENCLOSING_MARK.toInt() }
            .lowercase(Locale.ROOT)
            .filter { it.isLetterOrDigit() }
    }

    fun baseTitle(value: String): String {
        var result = value.trim()
        var previous: String
        do {
            previous = result
            result = versionTag.replace(result, "").trim()
            result = trailingYearTag.replace(result, "").trim()
            result = unbracketedVersion.replace(result, "").trim()
            result = trailingFeature.replace(result, "").trim()
        } while (result != previous)
        return result
    }

    fun matchScore(
        requestedTitle: String,
        requestedArtist: String,
        candidateTitle: String,
        candidateArtists: List<String>
    ): Int? {
        if (normalize(requestedTitle).isBlank() || normalize(candidateTitle).isBlank()) return null

        // El artista es una condición obligatoria, incluso para títulos exactos
        // o variantes normalizadas. El título por sí solo nunca atribuye un anime.
        if (!artistMatches(requestedArtist, candidateArtists)) return null

        if (normalize(requestedTitle) == normalize(candidateTitle)) return 3

        val requestedBase = normalize(baseTitle(requestedTitle))
        val candidateBase = normalize(baseTitle(candidateTitle))
        if (requestedBase.isNotBlank() && requestedBase == candidateBase) return 2

        val requestedTokens = tokens(baseTitle(requestedTitle))
        val candidateTokens = tokens(baseTitle(candidateTitle))
        // No aplicar similitud aproximada a títulos de una sola palabra.
        if (requestedTokens.size < 2 || candidateTokens.size < 2) return null
        val union = requestedTokens union candidateTokens
        val overlap = requestedTokens intersect candidateTokens
        val similarity = overlap.size.toDouble() / union.size.toDouble()
        return if (similarity >= 0.80) 1 else null
    }

    /**
     * Excepción controlada: solo acepta título normalizado exacto cuando AnimeThemes
     * no entrega ningún crédito de artista. No permite similitud ni sufijos normalizados.
     */
    fun isExactTitleWithoutArtist(
        requestedTitle: String,
        candidateTitle: String,
        candidateArtists: List<String>
    ): Boolean =
        candidateArtists.isEmpty() &&
            normalize(requestedTitle).isNotBlank() &&
            normalize(requestedTitle) == normalize(candidateTitle)

    // Variantes de romanización observadas en los créditos de este tema:
    // AudD: KISIDA KYODAN & THE AKEBOSI ROCKETS
    // AnimeThemes: Kishida Kyoudan & The Akeboshi Rockets
    // Solo se canonicalizan estas grafías conocidas; no se relaja el umbral general.
    private fun normalizeArtist(value: String): String =
        normalize(value)
            .replace("kisida", "kishida")
            .replace("kyodan", "kyoudan")
            .replace("akebosi", "akeboshi")

    fun artistMatches(requested: String, candidates: List<String>): Boolean {
        val wanted = normalizeArtist(requested)
        if (wanted.isBlank()) return false
        return candidates.any { candidate ->
            val actual = normalizeArtist(candidate)
            if (actual.isBlank()) false
            else if (actual == wanted) true
            else {
                val wantedTokens = tokens(requested)
                val actualTokens = tokens(candidate)
                if (wantedTokens.size < 2 || actualTokens.size < 2) false
                else {
                    val union = wantedTokens union actualTokens
                    (wantedTokens intersect actualTokens).size.toDouble() / union.size.toDouble() >= 0.80
                }
            }
        }
    }

    private fun tokens(value: String): Set<String> =
        tokenSplit.split(normalizeWords(value)).filter { it.isNotBlank() }.toSet()

    private fun normalizeWords(value: String): String {
        val compatible = Normalizer.normalize(value, Normalizer.Form.NFKC)
        val decomposed = Normalizer.normalize(compatible, Normalizer.Form.NFD)
        return decomposed
            .filterNot { Character.getType(it) == Character.NON_SPACING_MARK.toInt() ||
                Character.getType(it) == Character.COMBINING_SPACING_MARK.toInt() ||
                Character.getType(it) == Character.ENCLOSING_MARK.toInt() }
            .lowercase(Locale.ROOT)
    }
}

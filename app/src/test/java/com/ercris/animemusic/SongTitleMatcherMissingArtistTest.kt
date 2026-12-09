package com.ercris.animemusic

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SongTitleMatcherMissingArtistTest {
    @Test
    fun exactTitleWithoutArtistIsAccepted() {
        assertTrue(
            SongTitleMatcher.isExactTitleWithoutArtist(
                requestedTitle = "Wind",
                candidateTitle = "Wind",
                candidateArtists = emptyList()
            )
        )
    }

    @Test
    fun normalizedExactTitleWithoutArtistIsAccepted() {
        assertTrue(
            SongTitleMatcher.isExactTitleWithoutArtist(
                requestedTitle = "WÍND!",
                candidateTitle = "wind",
                candidateArtists = emptyList()
            )
        )
    }

    @Test
    fun differentTitleWithoutArtistIsRejected() {
        assertFalse(
            SongTitleMatcher.isExactTitleWithoutArtist(
                requestedTitle = "Wind",
                candidateTitle = "Wind of Change",
                candidateArtists = emptyList()
            )
        )
    }

    @Test
    fun exactTitleWithDifferentCreditedArtistIsRejectedByFallback() {
        assertFalse(
            SongTitleMatcher.isExactTitleWithoutArtist(
                requestedTitle = "Wind",
                candidateTitle = "Wind",
                candidateArtists = listOf("Different Artist")
            )
        )
    }

    @Test
    fun titleWithVersionSuffixIsNotAcceptedAsExactFallback() {
        assertFalse(
            SongTitleMatcher.isExactTitleWithoutArtist(
                requestedTitle = "Wind",
                candidateTitle = "Wind (TV Size)",
                candidateArtists = emptyList()
            )
        )
    }

    @Test
    fun regularMatcherStillRejectsMissingArtist() {
        assertFalse(
            SongTitleMatcher.matchScore(
                requestedTitle = "Wind",
                requestedArtist = "Akeboshi",
                candidateTitle = "Wind",
                candidateArtists = emptyList()
            ) != null
        )
    }
}

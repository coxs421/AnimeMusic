package com.ercris.animemusic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SongTitleMatcherTest {
    @Test fun removesKnownVersionLabels() {
        assertEquals("TOGE", SongTitleMatcher.baseTitle("TOGE (Instrumental)"))
        assertEquals("Duvet", SongTitleMatcher.baseTitle("Duvet (TV Size)"))
        assertEquals("Duvet", SongTitleMatcher.baseTitle("Duvet (TV Size) [Instrumental]"))
        assertEquals("Again", SongTitleMatcher.baseTitle("Again - Off Vocal"))
        assertEquals("Song", SongTitleMatcher.baseTitle("Song feat. Guest Artist"))
    }

    @Test fun removesTrailingYearInSquareBracketsAndParentheses() {
        assertEquals("HIGHSCHOOL OF THE DEAD", SongTitleMatcher.baseTitle("HIGHSCHOOL OF THE DEAD[2021]"))
        assertEquals("HIGHSCHOOL OF THE DEAD", SongTitleMatcher.baseTitle("HIGHSCHOOL OF THE DEAD [2021]"))
        assertEquals("HIGHSCHOOL OF THE DEAD", SongTitleMatcher.baseTitle("HIGHSCHOOL OF THE DEAD (2021)"))
        assertEquals("HIGHSCHOOL OF THE DEAD", SongTitleMatcher.baseTitle("HIGHSCHOOL OF THE DEAD [Instrumental] [2021]"))
        assertEquals("Song 2021", SongTitleMatcher.baseTitle("Song 2021"))
        assertEquals("Song [12]", SongTitleMatcher.baseTitle("Song [12]"))
    }

    @Test fun bracketedYearAllowsExactAnimeThemesTitleMatchWithSameArtist() {
        assertEquals(
            2,
            SongTitleMatcher.matchScore(
                "HIGHSCHOOL OF THE DEAD[2021]",
                "KISIDA KYODAN & THE AKEBOSI ROCKETS",
                "HIGHSCHOOL OF THE DEAD",
                listOf("Kishida Kyoudan & The Akeboshi Rockets")
            )
        )
        assertNull(
            SongTitleMatcher.matchScore(
                "HIGHSCHOOL OF THE DEAD[2021]",
                "KISIDA KYODAN & THE AKEBOSI ROCKETS",
                "HIGHSCHOOL OF THE DEAD",
                listOf("Different Artist")
            )
        )
    }

    @Test fun matchesHighschoolOfTheDeadAudDArtistSpellingToAnimeThemesCredit() {
        assertTrue(SongTitleMatcher.artistMatches(
            "KISIDA KYODAN & THE AKEBOSI ROCKETS",
            listOf("Kishida Kyoudan & The Akeboshi Rockets")
        ))
        assertEquals(2, SongTitleMatcher.matchScore(
            "HIGHSCHOOL OF THE DEAD[2021]",
            "KISIDA KYODAN & THE AKEBOSI ROCKETS",
            "HIGHSCHOOL OF THE DEAD",
            listOf("Kishida Kyoudan & The Akeboshi Rockets")
        ))
        assertNull(SongTitleMatcher.matchScore(
            "HIGHSCHOOL OF THE DEAD[2021]",
            "KISIDA KYODAN & THE AKEBOSI ROCKETS",
            "HIGHSCHOOL OF THE DEAD",
            listOf("Kishida Kyoudan & Different Band")
        ))
    }

    @Test fun exactAndBaseMatchesRequireTheSameCreditedArtist() {
        assertEquals(3, SongTitleMatcher.matchScore("Again", "YUI", "Again", listOf("YUI")))
        assertEquals(2, SongTitleMatcher.matchScore(
            "Again (Instrumental)", "YUI", "Again", listOf("YUI")
        ))
        assertNull(SongTitleMatcher.matchScore("TOGE", "AKASAKI", "TOGE", listOf("Different Artist")))
        assertNull(SongTitleMatcher.matchScore("TOGE", "AKASAKI", "TOGE", emptyList()))
        assertNull(SongTitleMatcher.matchScore("TOGE", "", "TOGE", listOf("AKASAKI")))
    }

    @Test fun togeByAkasakiCannotMatchTitleOnlyAnimeThemesEntries() {
        assertNull(SongTitleMatcher.matchScore("TOGE", "AKASAKI", "TOGE", emptyList()))
        assertNull(SongTitleMatcher.matchScore("TOGE (Instrumental)", "AKASAKI", "TOGE", listOf("Another Artist")))
        assertEquals(3, SongTitleMatcher.matchScore("TOGE", "AKASAKI", "TOGE", listOf("AKASAKI")))
    }

    @Test fun normalizesDiacriticsAndFullWidthCharacters() {
        assertEquals(SongTitleMatcher.normalize("Tōge"), SongTitleMatcher.normalize("Toge"))
        assertEquals(SongTitleMatcher.normalize("ＴＯＧＥ"), SongTitleMatcher.normalize("TOGE"))
        assertEquals(3, SongTitleMatcher.matchScore("Tōge", "Artist", "Toge", listOf("Artist")))
    }

    @Test fun fuzzyMatchRequiresArtistAndMultipleWords() {
        assertEquals(
            1,
            SongTitleMatcher.matchScore(
                "The Very Beautiful Anime World", "Utada Hikaru",
                "Very Beautiful Anime World", listOf("Utada Hikaru")
            )
        )
        assertNull(
            SongTitleMatcher.matchScore(
                "The Very Beautiful Anime World", "Utada Hikaru",
                "Very Beautiful Anime World", listOf("Different Artist")
            )
        )
        assertNull(
            SongTitleMatcher.matchScore(
                "Wind", "Akeboshi", "Winds", listOf("Akeboshi")
            )
        )
    }

    @Test fun rejectsUnrelatedAndGenericTitles() {
        assertNull(SongTitleMatcher.matchScore("TOGE", "Artist", "Other Song", listOf("Artist")))
        assertNull(SongTitleMatcher.matchScore("Silhouette", "Artist", "Silhouettes", listOf("Artist")))
        assertNull(SongTitleMatcher.matchScore("Blue Bird", "Artist A", "Blue Birds", listOf("Artist B")))
    }

    @Test fun supportsJapaneseTitlesAndPunctuation() {
        assertEquals(3, SongTitleMatcher.matchScore("青のすみか", "Tatsuya Kitani", "青のすみか", listOf("Tatsuya Kitani")))
        assertEquals(3, SongTitleMatcher.matchScore("零-zero-", "Artist", "零 ZERO", listOf("Artist")))
    }

    @Test fun artistMatchingIsConservativeForSingleWordNames() {
        assertTrue(SongTitleMatcher.artistMatches("AKASAKI", listOf("AKASAKI")))
        assertNull(SongTitleMatcher.matchScore("TOGE", "AKASAKI", "TOGE", listOf("AKASAKI feat. Guest")))
    }
}

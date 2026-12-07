package com.ercris.animemusic

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AnimeStreamingAvailabilityTest {
    @Test
    fun normalizesUnicodeAnimeTitlesForExactMatching() {
        assertEquals(
            AnimeStreamingAvailability.normalizeTitle("SPY×FAMILY"),
            AnimeStreamingAvailability.normalizeTitle("Spy x Family")
        )
    }

    @Test
    fun selectsOnlyAnExactTvTitleMatch() {
        val search = JSONObject().put(
            "results",
            JSONArray()
                .put(JSONObject().put("id", 100).put("name", "Spy Family").put("original_name", "Spy Family"))
                .put(JSONObject().put("id", 200).put("name", "SPY x FAMILY").put("original_name", "SPY×FAMILY"))
        )
        assertEquals(200, AnimeStreamingAvailability.findExactTvId(search, "SPY×FAMILY") ?: -1)
        // A near-match must not be accepted merely because it appears in the search results.
        assertNull(AnimeStreamingAvailability.findExactTvId(search, "SPY FAMILIY"))
    }

    @Test
    fun returnsStreamingProvidersButExcludesRentAndBuy() {
        val region = JSONObject()
            .put("flatrate", JSONArray()
                .put(JSONObject().put("provider_name", "Crunchyroll"))
                .put(JSONObject().put("provider_name", "Netflix")))
            .put("free", JSONArray()
                .put(JSONObject().put("provider_name", "Free Service")))
            .put("ads", JSONArray()
                .put(JSONObject().put("provider_name", "Ad Service")))
            .put("rent", JSONArray()
                .put(JSONObject().put("provider_name", "Rental Store")))
            .put("buy", JSONArray()
                .put(JSONObject().put("provider_name", "Buy Store")))

        assertEquals(
            listOf("Crunchyroll", "Netflix", "Free Service", "Ad Service"),
            AnimeStreamingAvailability.extractProviders(region)
        )
    }

    @Test
    fun removesDuplicateProvidersAcrossAvailabilityCategories() {
        val region = JSONObject()
            .put("flatrate", JSONArray().put(JSONObject().put("provider_name", "Crunchyroll")))
            .put("free", JSONArray().put(JSONObject().put("provider_name", "CRUNCHYROLL")))

        assertEquals(listOf("Crunchyroll"), AnimeStreamingAvailability.extractProviders(region))
    }
}

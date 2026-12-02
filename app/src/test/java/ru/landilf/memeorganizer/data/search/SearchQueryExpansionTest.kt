package ru.landilf.memeorganizer.data.search

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchQueryExpansionTest {
    @Test
    fun `expands cyrillic laughter with cross language terms`() {
        assertEquals(
            "ахахаха смех хахаха hahaha",
            SearchQueryExpansion.expand("ахахаха").value
        )
    }

    @Test
    fun `expands latin laughter without duplicating existing terms`() {
        assertEquals(
            "hahaha смех хахаха",
            SearchQueryExpansion.expand("hahaha смех").value
        )
    }

    @Test
    fun `leaves regular query unchanged`() {
        val result = SearchQueryExpansion.expand("кот в капюшоне")

        assertEquals("кот в капюшоне", result.value)
        assertEquals("laughter-v2", result.version)
    }

    @Test
    fun `normalizes case and surrounding whitespace before expansion`() {
        assertEquals(SearchQueryExpansion.expand("кот"), SearchQueryExpansion.expand(" КОТ "))
        assertEquals(
            SearchQueryExpansion.expand("hahaha смех"),
            SearchQueryExpansion.expand("  HAHAHA СМЕХ  ")
        )
    }

    @Test
    fun `normalizes case independently of device locale`() {
        val previous = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("tr"))
            assertEquals("image", SearchQueryExpansion.expand(" IMAGE ").value)
        } finally {
            java.util.Locale.setDefault(previous)
        }
    }
}

package ru.landilf.memeorganizer.data.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchHistoryTest {
    @Test
    fun repeatedQueryMovesToFrontWithoutLosingSymbols() {
        val history = SearchHistory().record("Кот").record(")").record(" кот ")
        assertEquals(listOf("кот", ")"), history.queries)
        assertEquals(history, history.record("  "))
    }

    @Test
    fun disabledHistoryKeepsPreviousEntriesWithoutReordering() {
        val paused = SearchHistory().record("a").record("b").copy(enabled = false)
        assertEquals(paused, paused.record("c").record("a"))
    }

    @Test
    fun onlyTwentyMostRecentQueriesRemain() {
        val history = (1..21).fold(SearchHistory()) { current, i -> current.record("$i") }
        assertEquals((21 downTo 2).map { "$it" }, history.queries)
    }
}

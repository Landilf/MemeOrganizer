package ru.landilf.memeorganizer.presentation.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.landilf.memeorganizer.data.settings.SearchHistory

class SearchHistoryUiStateTest {
    @Test
    fun blankSearchShowsAllTwentyQueriesInStoredOrder() {
        val queries = (20 downTo 1).map { it.toString() }
        val state = SearchHistoryUiState(SearchHistory(queries = queries))
        assertEquals(queries, state.recentQueries(""))
        assertTrue(state.recentQueries(")").isEmpty())
        assertEquals(20, state.history?.queries?.size)
    }
}

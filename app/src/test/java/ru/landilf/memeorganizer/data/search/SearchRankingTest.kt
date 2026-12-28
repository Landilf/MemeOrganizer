package ru.landilf.memeorganizer.data.search

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchRankingTest {
    @Test
    fun rejectedOutlierDoesNotChangeNormalizationOrRanks() {
        val ranking =
            rankSearchResults(
                relevantIndexes = listOf(0, 2),
                denseScores = listOf(0.3f, 0.99f, 0.4f),
                bm25Scores = listOf(4f, 3f, 2f),
                denseWeight = 0.75f,
                bm25Weight = 0.25f,
            )
        assertEquals(listOf(2, 0), ranking.ranked)
        assertEquals(mapOf(2 to 1, 0 to 2), ranking.displayedRanks)
        assertEquals(mapOf(2 to 0.75f, 0 to 0.25f), ranking.finalScores)
    }

    @Test
    fun equalScoresKeepCandidateOrderAndStayFinite() {
        val ranking = rankSearchResults(listOf(1, 0), listOf(0f, 0f), listOf(2f, 2f), 0.5f, 0.5f)
        assertEquals(listOf(1, 0), ranking.ranked)
        assertEquals(mapOf(1 to 0f, 0 to 0f), ranking.finalScores)
    }
}

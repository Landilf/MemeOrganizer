package ru.landilf.memeorganizer.data.storage.repository

import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import ru.landilf.memeorganizer.data.search.ExpandedSearchQuery
import ru.landilf.memeorganizer.data.search.SearchRelevanceDecision
import ru.landilf.memeorganizer.data.search.rankSearchResults
import ru.landilf.memeorganizer.data.storage.dao.SearchDocumentRow
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeEntity
import ru.landilf.memeorganizer.data.storage.entities.search.ExtractedTextChunkEntity

class SearchDiagnosticsTest {
    private val events = mutableListOf<JSONObject>()
    private val diagnostics =
        SearchDiagnostics(
            loadMemes = { ids ->
                ids.reversed()
                    .filterNot { it == 2L }
                    .map { MemeEntity(it, "name", "image", "image/png", 0, "hash$it", "file") }
            },
            record = { type, payload ->
                assertEquals("search_impression", type)
                events.add(payload)
            },
        )

    @Test
    fun rankedFirstThenClosestRejectedWithStableTiesAndLimit() {
        val dense = MutableList(25) { 0f }.apply { this[6] = 0.2f }
        val lexical = MutableList(25) { 0f }.apply { this[5] = 1.8f }
        val ranked = listOf(23, 22)
        val indexes = diagnostics.diagnosticIndexes(ranked, dense.indices, dense, lexical, 2f)
        assertEquals(20, indexes.size)
        assertEquals(listOf(23, 22, 5, 6, 0, 1), indexes.take(6))
        assertEquals(20, indexes.distinct().size)
    }

    @Test
    fun symbolSnapshotSkipsMissingRowsWithoutRenumberingAndOmitsDenseScores() = runTest {
        val chunk = ExtractedTextChunkEntity(0, 1, "ocr", 45, ":)", "v1", 0)
        val indexed =
            (1L..3L).map { id ->
                val row = SearchDocumentRow(id, "description", "a\u001f\u001fb")
                val chunks = if (id == 1L) listOf(chunk) else emptyList()
                IndexedDocument(SearchDocument(row, chunks), null, 1)
            }
        val rejected = SearchRelevanceDecision(3, 2f, false, false, false, false)
        val accepted = rejected.copy(passedBySymbol = true)
        val scores =
            SearchScores(
                listOf(0f, 0f, 0f),
                listOf(2f, 3f, 0f),
                listOf(accepted, accepted, rejected),
                null,
                1,
            )
        val ranking = rankSearchResults(listOf(1, 0), scores.denseScores, scores.bm25Scores, 0f, 1f)
        val rows = diagnostics.candidatesJson(indexed, scores, 2f, false, ranking)
        assertEquals(2, rows.length())
        val shown = rows.getJSONObject(0)
        assertEquals("hash1", shown.getString("file_hash"))
        assertEquals(2, shown.getInt("rank"))
        assertEquals(2, shown.getInt("diagnostic_order"))
        assertTrue(shown.getBoolean("displayed"))
        assertTrue(shown.getJSONObject("relevance").getBoolean("passed_by_symbol"))
        val input = shown.getJSONObject("candidate_input")
        assertEquals(2, input.getJSONArray("tags").length())
        assertEquals(
            45L,
            input.getJSONArray("extracted_text_chunks").getJSONObject(0).getLong("timestamp_ms"),
        )
        val values = shown.getJSONObject("scores")
        assertSame(JSONObject.NULL, values.get("text_raw"))
        assertSame(JSONObject.NULL, values.get("text_normalized"))
        val hidden = rows.getJSONObject(1)
        assertFalse(hidden.getBoolean("displayed"))
        assertSame(JSONObject.NULL, hidden.get("rank"))
        assertSame(JSONObject.NULL, hidden.getJSONObject("scores").get("final"))
    }

    @Test
    fun rejectedDenseCandidateKeepsRawScoresWithoutRanking() = runTest {
        val document = SearchDocument(SearchDocumentRow(1, "", ""), emptyList())
        val rejected = SearchRelevanceDecision(1, 2f, false, false, false, false)
        val scores = SearchScores(listOf(0.125f), listOf(1f), listOf(rejected), 1, 2)
        val rows =
            diagnostics.candidatesJson(
                listOf(IndexedDocument(document, null, 1)),
                scores,
                bm25Threshold = 2f,
                denseUsed = true,
            )
        val candidate = rows.getJSONObject(0)
        assertFalse(candidate.getJSONObject("relevance").getBoolean("passed_relevance_filter"))
        val values = candidate.getJSONObject("scores")
        assertEquals(0.125, values.getDouble("text_raw"), 0.0)
        assertEquals(1.0, values.getDouble("bm25_raw"), 0.0)
        for (key in listOf("text_normalized", "bm25_normalized", "final")) {
            assertSame(JSONObject.NULL, values.get(key))
        }
    }

    @Test
    fun emptyAndRankedImpressionsDistinguishUnmeasuredStagesFromZero() = runTest {
        for (ranked in listOf(false, true)) {
            diagnostics.recordSearchImpression(
                query = "q",
                releaseTag = "v1",
                packageLoadMs = 1,
                packageCacheHit = true,
                databaseMs = 2,
                modelMs = null,
                denseMs = null,
                bm25Ms = null,
                totalMs = 5,
                corpusSize = 0,
                bm25Threshold = 2f,
                expandedQuery = ExpandedSearchQuery("expanded", "v"),
                searchId = if (ranked) "result-id" else "empty-id",
                fusionMs = if (ranked) 0L else null,
                cacheHit = if (ranked) false else null,
            )
        }
        val empty = events.first()
        assertEquals(0, empty.getJSONArray("candidates").length())
        assertEquals("expanded", empty.getString("expanded_query"))
        assertSame(JSONObject.NULL, empty.get("query_embedding_cache_hit"))
        fun fusion(event: JSONObject) =
            event.getJSONObject("latency_ms").getJSONObject("scoring").get("fusion")
        assertSame(JSONObject.NULL, fusion(empty))
        assertEquals(0L, fusion(events.last()))
        assertEquals("result-id", events.last().getString("search_id"))
        assertFalse(events.last().getBoolean("query_embedding_cache_hit"))
    }
}

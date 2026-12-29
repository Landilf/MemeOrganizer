package ru.landilf.memeorganizer.data.storage.repository

import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import ru.landilf.memeorganizer.data.search.ExpandedSearchQuery
import ru.landilf.memeorganizer.data.search.SearchRanking
import ru.landilf.memeorganizer.data.search.SearchRelevance
import ru.landilf.memeorganizer.data.search.SearchRelevanceDecision
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeEntity

internal class StageTimer {
    private var nanos = 0L
    private var measured = false

    inline fun <T> measure(block: () -> T): T {
        val start = android.os.SystemClock.elapsedRealtimeNanos()
        try {
            return block()
        } finally {
            nanos += android.os.SystemClock.elapsedRealtimeNanos() - start
            measured = true
        }
    }

    // Sum sub-millisecond document checks before converting to milliseconds.
    fun milliseconds(): Any = if (measured) nanos / 1_000_000L else JSONObject.NULL
}

internal class SearchTimings {
    var reused: Boolean? = null
    var databaseMs = 0L
    val open = StageTimer()
    val encode = StageTimer()
    val cacheWrite = StageTimer()
    val prepare = StageTimer()
    val prefix = StageTimer()
    val symbol = StageTimer()
    val fuzzy = StageTimer()
    val spacing = StageTimer()
    val mixedScriptOcr = StageTimer()
    val fetch = StageTimer()

    fun json(
        packageMs: Long,
        databaseMs: Long,
        modelMs: Long?,
        denseMs: Long?,
        bm25Ms: Long?,
        fusionMs: Long?,
        cacheMs: Long?,
        totalMs: Long,
    ) =
        JSONObject()
            .put("model_package_load", packageMs)
            .put("database_search", databaseMs)
            .put("document_preparation", prepare.milliseconds())
            .put("result_fetch", fetch.milliseconds())
            .put("query_embedding_cache_lookup", cacheMs ?: JSONObject.NULL)
            .put("query_embedding_cache_write", cacheWrite.milliseconds())
            .put(
                "model",
                JSONObject()
                    .put("text_encoder", modelMs ?: JSONObject.NULL)
                    .put("text_encoder_reused", reused ?: JSONObject.NULL)
                    .put("text_encoder_open", open.milliseconds())
                    .put("text_encoder_encode", encode.milliseconds())
                    .put("visual_text_encoder", JSONObject.NULL)
                    .put("reranker", JSONObject.NULL),
            )
            .put(
                "scoring",
                JSONObject()
                    .put("dense", denseMs ?: JSONObject.NULL)
                    .put("bm25", bm25Ms ?: JSONObject.NULL)
                    .put("fusion", fusionMs ?: JSONObject.NULL)
                    .put("prefix", prefix.milliseconds())
                    .put("symbol", symbol.milliseconds())
                    .put("fuzzy", fuzzy.milliseconds())
                    .put("spacing", spacing.milliseconds())
                    .put("mixed_script_ocr", mixedScriptOcr.milliseconds()),
            )
            .put("total", totalMs)
}

internal class SearchDiagnostics(
    private val loadMemes: suspend (List<Long>) -> List<MemeEntity>,
    private val record: suspend (String, JSONObject) -> Unit,
) {
    fun diagnosticIndexes(
        ranked: List<Int>,
        totalCandidates: IntRange,
        denseScores: List<Float>,
        bm25Scores: List<Float>,
        bm25Threshold: Float,
    ): List<Int> {
        val rankedSet = ranked.toHashSet()
        val rejected =
            totalCandidates.filterNot(rankedSet::contains).sortedByDescending { index ->
                maxOf(
                    denseScores[index] / SearchRelevance.DENSE_THRESHOLD,
                    bm25Scores[index] / bm25Threshold,
                )
            }
        return (ranked + rejected).take(MAX_LOGGED_CANDIDATES)
    }

    suspend fun candidatesJson(
        indexed: List<IndexedDocument>,
        scores: SearchScores,
        bm25Threshold: Float,
        denseUsed: Boolean,
        ranking: SearchRanking? = null,
    ): JSONArray {
        val candidateIndexes =
            diagnosticIndexes(
                ranking?.ranked.orEmpty(),
                indexed.indices,
                scores.denseScores,
                scores.bm25Scores,
                bm25Threshold,
            )
        val memesById =
            loadMemes(candidateIndexes.map { indexed[it].document.memeId }).associateBy { it.id }
        return JSONArray().apply {
            candidateIndexes.forEachIndexed { diagnosticOrder, index ->
                val document = indexed[index].document
                val meme = memesById[document.memeId] ?: return@forEachIndexed
                val displayedRank = ranking?.displayedRanks?.get(index)
                put(
                    JSONObject()
                        .put("diagnostic_order", diagnosticOrder + 1)
                        .put("rank", displayedRank ?: JSONObject.NULL)
                        .put("displayed", displayedRank != null)
                        .put("file_hash", meme.contentHash)
                        .put("file_name", meme.fileName)
                        .put("mime_type", meme.mimeType)
                        .put(
                            "candidate_input",
                            JSONObject()
                                .put("description", document.description)
                                .put(
                                    "tags",
                                    JSONArray(
                                        document.tags.split('\u001f').filter(String::isNotBlank)
                                    ),
                                )
                                .put(
                                    "extracted_text_chunks",
                                    JSONArray().apply {
                                        document.extractedChunks.forEach { chunk ->
                                            put(
                                                JSONObject()
                                                    .put("source", chunk.source)
                                                    .put("timestamp_ms", chunk.timestampMs)
                                                    .put("text", chunk.text)
                                                    .put("model_release_tag", chunk.modelReleaseTag)
                                            )
                                        }
                                    },
                                )
                                .put("indexed_text", documentText(document)),
                        )
                        .put(
                            "scores",
                            JSONObject()
                                .put(
                                    "text_raw",
                                    if (denseUsed) scores.denseScores[index] else JSONObject.NULL,
                                )
                                .put("bm25_raw", scores.bm25Scores[index])
                                .put(
                                    "text_normalized",
                                    if (denseUsed)
                                        ranking?.normalizedDenseByIndex?.get(index)
                                            ?: JSONObject.NULL
                                    else JSONObject.NULL,
                                )
                                .put(
                                    "bm25_normalized",
                                    ranking?.normalizedBm25ByIndex?.get(index) ?: JSONObject.NULL,
                                )
                                .put("final", ranking?.finalScores?.get(index) ?: JSONObject.NULL),
                        )
                        .put("relevance", relevanceDecisionJson(scores.relevanceDecisions[index]))
                )
            }
        }
    }

    suspend fun recordSearchImpression(
        query: String,
        releaseTag: String,
        packageLoadMs: Long,
        packageCacheHit: Boolean,
        databaseMs: Long,
        modelMs: Long?,
        denseMs: Long?,
        bm25Ms: Long?,
        totalMs: Long,
        corpusSize: Int,
        bm25Threshold: Float,
        expandedQuery: ExpandedSearchQuery,
        timings: SearchTimings = SearchTimings(),
        cacheHit: Boolean? = null,
        cacheMs: Long? = null,
        candidates: JSONArray = JSONArray(),
        searchId: String = UUID.randomUUID().toString(),
        fusionMs: Long? = null,
    ) {
        record(
            "search_impression",
            JSONObject()
                .put("search_id", searchId)
                .put("query_text", query)
                .put("expanded_query", expandedQuery.value)
                .put("query_expansion_version", expandedQuery.version)
                .put("model_release_tag", releaseTag)
                .put("model_package_cache_hit", packageCacheHit)
                .put("query_embedding_cache_hit", cacheHit ?: JSONObject.NULL)
                .put("relevance_filter", relevanceFilterJson(corpusSize, bm25Threshold))
                .put(
                    "latency_ms",
                    timings.json(
                        packageLoadMs,
                        databaseMs,
                        modelMs,
                        denseMs,
                        bm25Ms,
                        fusionMs,
                        cacheMs,
                        totalMs,
                    ),
                )
                .put("candidates", candidates),
        )
    }

    private fun relevanceFilterJson(corpusSize: Int, bm25Threshold: Float) =
        JSONObject()
            .put("corpus_size", corpusSize)
            .put("raw_cosine_gte", SearchRelevance.DENSE_THRESHOLD)
            .put("raw_bm25_gte", bm25Threshold)

    private fun relevanceDecisionJson(decision: SearchRelevanceDecision) =
        JSONObject()
            .put("corpus_size", decision.corpusSize)
            .put("raw_cosine_gte", SearchRelevance.DENSE_THRESHOLD)
            .put("raw_bm25_gte", decision.bm25Threshold)
            .put("exact_tag_match", decision.exactTagMatch)
            .put("passed_by_dense", decision.passedByDense)
            .put("passed_by_bm25", decision.passedByBm25)
            .put("passed_by_exact_tag", decision.passedByExactTag)
            .put("passed_by_prefix", decision.passedByPrefix)
            .put("passed_by_symbol", decision.passedBySymbol)
            .put("passed_by_fuzzy", decision.passedByFuzzy)
            .put("passed_by_spacing", decision.passedBySpacing)
            .put("passed_by_mixed_script_ocr", decision.passedByMixedScriptOcr)
            .put("passed_relevance_filter", decision.passed)

    private companion object {
        const val MAX_LOGGED_CANDIDATES = 20
    }
}

internal fun elapsedMs(startedAt: Long): Long =
    (android.os.SystemClock.elapsedRealtimeNanos() - startedAt) / 1_000_000L

package ru.landilf.memeorganizer.data.storage.repository

import ru.landilf.memeorganizer.data.search.EmbeddingCodec
import ru.landilf.memeorganizer.data.search.LexicalFallback
import ru.landilf.memeorganizer.data.search.SearchRelevance
import ru.landilf.memeorganizer.data.search.SearchRelevanceDecision
import ru.landilf.memeorganizer.data.search.SimpleBm25
import ru.landilf.memeorganizer.domain.model.ml.ExtractedTextSource

internal data class SearchScores(
    val denseScores: List<Float>,
    val bm25Scores: List<Float>,
    val relevanceDecisions: List<SearchRelevanceDecision>,
    val denseMs: Long?,
    val bm25Ms: Long,
) {
    val relevantIndexes = relevanceDecisions.indices.filter { relevanceDecisions[it].passed }
}

internal fun scoreDocuments(
    corpus: SearchCorpus,
    query: String,
    expandedQuery: String,
    queryEmbedding: FloatArray?,
    symbolQuery: Boolean,
    timings: SearchTimings,
): SearchScores {

    val indexed = corpus.indexed
    val corpusSize = indexed.size
    val documentsText = corpus.texts
    val denseStartedAt = android.os.SystemClock.elapsedRealtimeNanos()
    val denseScores =
        indexed.map {
            if (queryEmbedding == null) return@map 0f
            EmbeddingCodec.cosine(queryEmbedding, it.vector)
        }
    val denseMs = if (symbolQuery) null else elapsedMs(denseStartedAt)
    val bm25StartedAt = android.os.SystemClock.elapsedRealtimeNanos()
    val bm25 = corpus.bm25
    val bm25Scores = bm25.scores(expandedQuery).toList()
    val bm25Ms = elapsedMs(bm25StartedAt)
    val queryTokens = SimpleBm25.tokenize(query)
    val spacingQuery = LexicalFallback.SpacingQuery(query)
    val relevanceDecisions =
        indexed.mapIndexed { index, item ->
            val document = item.document
            SearchRelevance.evaluate(
                query = query,
                tags = document.tags,
                corpusSize = corpusSize,
                denseScore = denseScores[index],
                bm25Score = bm25Scores[index],
                prefixMatch =
                    !symbolQuery &&
                        timings.prefix.measure {
                            LexicalFallback.prefixMatch(queryTokens, bm25.tokens[index])
                        },
                symbolMatch =
                    symbolQuery &&
                        timings.symbol.measure {
                            LexicalFallback.symbolMatch(query, documentsText[index])
                        },
                fuzzyMatch =
                    !symbolQuery &&
                        timings.fuzzy.measure {
                            LexicalFallback.fuzzyMatch(queryTokens, bm25.tokens[index])
                        },
                spacingMatch =
                    !symbolQuery &&
                        timings.spacing.measure {
                            spacingQuery.matchesDocument(documentsText[index])
                        },
                mixedScriptOcrMatch =
                    !symbolQuery &&
                        timings.mixedScriptOcr.measure {
                            document.extractedChunks.any {
                                it.source == ExtractedTextSource.Ocr.storageValue &&
                                    LexicalFallback.mixedScriptOcrMatch(query, it.text)
                            }
                        },
            )
        }
    return SearchScores(denseScores, bm25Scores, relevanceDecisions, denseMs, bm25Ms)
}

package ru.landilf.memeorganizer.data.storage.repository

import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.core.logging.LightLogStore
import ru.landilf.memeorganizer.data.logging.IndexingEventLogger
import ru.landilf.memeorganizer.data.ml.LocalModelInstaller
import ru.landilf.memeorganizer.data.ml.TextEmbeddingEngine
import ru.landilf.memeorganizer.data.ml.TextModelPackage
import ru.landilf.memeorganizer.data.search.EmbeddingCodec
import ru.landilf.memeorganizer.data.search.ExpandedSearchQuery
import ru.landilf.memeorganizer.data.search.LexicalFallback
import ru.landilf.memeorganizer.data.search.QueryEmbeddingCache
import ru.landilf.memeorganizer.data.search.SearchQueryExpansion
import ru.landilf.memeorganizer.data.search.SearchRelevance
import ru.landilf.memeorganizer.data.search.SearchRelevanceDecision
import ru.landilf.memeorganizer.data.search.SimpleBm25
import ru.landilf.memeorganizer.data.storage.dao.ExtractedTextChunkDao
import ru.landilf.memeorganizer.data.storage.dao.MemeDao
import ru.landilf.memeorganizer.data.storage.dao.SearchDocumentRow
import ru.landilf.memeorganizer.data.storage.dao.TextEmbeddingDao
import ru.landilf.memeorganizer.data.storage.entities.search.ExtractedTextChunkEntity
import ru.landilf.memeorganizer.data.storage.entities.search.TextEmbeddingEntity
import ru.landilf.memeorganizer.data.storage.mappers.meme.MemeStorageMapper
import ru.landilf.memeorganizer.domain.model.ml.ExtractedTextSource
import ru.landilf.memeorganizer.domain.model.ml.IndexingProfile
import ru.landilf.memeorganizer.domain.model.search.MemeSearchResult
import ru.landilf.memeorganizer.domain.model.search.SearchPreparation
import ru.landilf.memeorganizer.domain.repository.MemeSearchRepository

private data class SearchDocument(
    val row: SearchDocumentRow,
    val extractedChunks: List<ExtractedTextChunkEntity>,
) {
    val memeId: Long
        get() = row.memeId

    val description: String
        get() = row.description

    val tags: String
        get() = row.tags
}

@Singleton
class MemeSearchRepositoryImpl
@Inject
constructor(
    private val installer: LocalModelInstaller,
    private val memeDao: MemeDao,
    private val embeddingDao: TextEmbeddingDao,
    private val extractedTextChunkDao: ExtractedTextChunkDao,
    private val mapper: MemeStorageMapper,
    private val lightLog: LightLogStore,
    private val indexingEventLogger: IndexingEventLogger,
    private val queryCache: QueryEmbeddingCache,
) : MemeSearchRepository {
    override suspend fun prepare(): SearchPreparation =
        withContext(Dispatchers.IO) {
            // Indexing is scheduled through WorkManager. Opening search must never synchronously
            // load
            // a model or process the whole library on the foreground path.
            SearchPreparation(installer.activePackage() != null, 0)
        }

    override suspend fun keepEncoderReady() {
        val encoder = installer.searchEncoder
        encoder.enter()
        try {
            try {
                installer.withModelFiles {
                    val model = installer.activePackage() ?: return@withModelFiles
                    encoder.use(model, { TextEmbeddingEngine.open(model) }) { _, _ -> Unit }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AppLogger.mlError(error) { "search.encoder.warmup_failed" }
            }
            awaitCancellation()
        } finally {
            encoder.leave()
        }
    }

    override suspend fun reindexAll(): SearchPreparation =
        installer.withModelFiles {
            val modelPackage =
                installer.activePackage() ?: return@withModelFiles SearchPreparation(false, 0)
            val documents = searchDocuments()
            AppLogger.ml { "index.rebuild documents=${documents.size}" }
            SearchPreparation(true, indexDocuments(modelPackage, documents, force = true))
        }

    override suspend fun indexMeme(memeId: Long, profile: IndexingProfile?): Unit =
        installer.withModelFiles {
            val modelPackage = installer.activePackage() ?: return@withModelFiles
            val document =
                searchDocuments().firstOrNull { it.memeId == memeId } ?: return@withModelFiles
            AppLogger.ml { "index.single meme_id=$memeId" }
            indexDocuments(
                modelPackage = modelPackage,
                documents = listOf(document),
                profile = profile,
            )
        }

    override suspend fun search(query: String): List<MemeSearchResult> =
        installer.withModelFiles {
            if (query.isBlank()) return@withModelFiles emptyList()
            val totalStartedAt = android.os.SystemClock.elapsedRealtimeNanos()
            val packageLoadStartedAt = android.os.SystemClock.elapsedRealtimeNanos()
            val loaded = installer.loadActivePackage() ?: return@withModelFiles emptyList()
            val modelPackage = loaded.model
            val packageLoadMs = elapsedMs(packageLoadStartedAt)
            val expandedQuery = SearchQueryExpansion.expand(query)
            val databaseStartedAt = android.os.SystemClock.elapsedRealtimeNanos()
            val documents = searchDocuments()
            val embeddings =
                embeddingDao.getByModel(modelPackage.modelSha256).associateBy { it.memeId }
            val indexed =
                documents.mapNotNull { document ->
                    embeddings[document.memeId]?.let { document to it }
                }
            val databaseMs = elapsedMs(databaseStartedAt)
            val corpusSize = indexed.size
            val bm25Threshold = SearchRelevance.bm25Threshold(corpusSize)
            if (indexed.isEmpty()) {
                recordEmptySearchImpression(
                    query = query,
                    modelPackage = modelPackage,
                    packageLoadMs = packageLoadMs,
                    packageCacheHit = loaded.cacheHit,
                    databaseMs = databaseMs,
                    modelMs = null,
                    denseMs = null,
                    bm25Ms = null,
                    totalMs = elapsedMs(totalStartedAt),
                    corpusSize = corpusSize,
                    bm25Threshold = bm25Threshold,
                    expandedQuery = expandedQuery,
                )
                return@withModelFiles emptyList()
            }

            val startedAt = android.os.SystemClock.elapsedRealtimeNanos()
            AppLogger.ml { "search.start query_length=${query.length} candidates=${indexed.size}" }
            val symbolQuery = LexicalFallback.isSymbolQuery(query)
            val cacheStartedAt = android.os.SystemClock.elapsedRealtimeNanos()
            val cachedEmbedding =
                if (symbolQuery) null
                else
                    try {
                        queryCache.get(modelPackage, expandedQuery)
                    } catch (error: Exception) {
                        AppLogger.mlError(error) { "search.query_cache.read_failed" }
                        null
                    }
            val cacheMs = if (symbolQuery) null else elapsedMs(cacheStartedAt)
            val timings = SearchTimings()
            val encodeStartedAt = android.os.SystemClock.elapsedRealtimeNanos()
            val queryEmbedding =
                if (symbolQuery) null
                else
                    cachedEmbedding
                        ?: installer.searchEncoder.use(
                            modelPackage,
                            open = {
                                timings.open.measure { TextEmbeddingEngine.open(modelPackage) }
                            },
                        ) { engine, reused ->
                            timings.reused = reused
                            timings.encode.measure { engine.encodeQuery(expandedQuery.value) }
                        }
            val encodeMs =
                if (!symbolQuery && cachedEmbedding == null) elapsedMs(encodeStartedAt) else null
            if (!symbolQuery && cachedEmbedding == null && queryEmbedding != null) {
                try {
                    timings.cacheWrite.measure {
                        queryCache.put(modelPackage, expandedQuery, queryEmbedding)
                    }
                } catch (error: Exception) {
                    AppLogger.mlError(error) { "search.query_cache.write_failed" }
                }
            }
            if (!symbolQuery) {
                AppLogger.ml {
                    "search.query_cache hit=${cachedEmbedding != null} lookup_ms=$cacheMs"
                }
            }
            val documentsText = timings.prepare.measure { indexed.map { documentText(it.first) } }
            val denseStartedAt = android.os.SystemClock.elapsedRealtimeNanos()
            val denseScores =
                indexed.map {
                    if (queryEmbedding == null) return@map 0f
                    EmbeddingCodec.cosine(
                        queryEmbedding,
                        EmbeddingCodec.decode(it.second.embedding, modelPackage.dimension),
                    )
                }
            val denseMs = if (symbolQuery) null else elapsedMs(denseStartedAt)
            val bm25StartedAt = android.os.SystemClock.elapsedRealtimeNanos()
            val bm25 = SimpleBm25(documentsText)
            val bm25Scores = bm25.scores(expandedQuery.value).toList()
            val bm25Ms = elapsedMs(bm25StartedAt)
            val queryTokens = SimpleBm25.tokenize(query)
            val spacingQuery = LexicalFallback.SpacingQuery(query)
            val relevanceDecisions =
                indexed.mapIndexed { index, (document, _) ->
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
            val relevantIndexes =
                relevanceDecisions.indices.filter { index -> relevanceDecisions[index].passed }
            if (relevantIndexes.isEmpty()) {
                recordEmptySearchImpression(
                    query = query,
                    modelPackage = modelPackage,
                    packageLoadMs = packageLoadMs,
                    packageCacheHit = loaded.cacheHit,
                    databaseMs = databaseMs,
                    modelMs = encodeMs,
                    timings = timings,
                    denseMs = denseMs,
                    bm25Ms = bm25Ms,
                    totalMs = elapsedMs(totalStartedAt),
                    corpusSize = corpusSize,
                    bm25Threshold = bm25Threshold,
                    expandedQuery = expandedQuery,
                    cacheHit = if (symbolQuery) null else cachedEmbedding != null,
                    cacheMs = cacheMs,
                    candidates =
                        candidatesJson(
                            indexed = indexed,
                            denseScores = denseScores,
                            bm25Scores = bm25Scores,
                            relevanceDecisions = relevanceDecisions,
                            candidateIndexes =
                                diagnosticIndexes(
                                    ranked = emptyList(),
                                    totalCandidates = indexed.indices,
                                    denseScores = denseScores,
                                    bm25Scores = bm25Scores,
                                    bm25Threshold = bm25Threshold,
                                ),
                            displayedRanks = emptyMap(),
                            normalizedDenseByIndex = emptyMap(),
                            normalizedBm25ByIndex = emptyMap(),
                            finalScores = emptyMap(),
                            denseUsed = !symbolQuery,
                        ),
                )
                return@withModelFiles emptyList()
            }
            val fusionStartedAt = android.os.SystemClock.elapsedRealtimeNanos()
            val normalizedDense = minMax(relevantIndexes.map(denseScores::get))
            val normalizedBm25 = minMax(relevantIndexes.map(bm25Scores::get))
            val normalizedDenseByIndex = relevantIndexes.zip(normalizedDense).toMap()
            val normalizedBm25ByIndex = relevantIndexes.zip(normalizedBm25).toMap()
            val finalScores =
                relevantIndexes.indices.associate { position ->
                    relevantIndexes[position] to
                        (modelPackage.denseWeight * normalizedDense[position] +
                            modelPackage.bm25Weight * normalizedBm25[position])
                }
            val ranked =
                relevantIndexes.sortedByDescending { index -> requireNotNull(finalScores[index]) }
            val displayedRanks =
                ranked.mapIndexed { position, index -> index to position + 1 }.toMap()
            val fusionMs = elapsedMs(fusionStartedAt)
            val memesById =
                timings.fetch.measure {
                    memeDao.getByIds(ranked.map { indexed[it].first.memeId }).associateBy { it.id }
                }
            val searchId = UUID.randomUUID().toString()
            val impressionAtMs = System.currentTimeMillis()
            val results =
                ranked.mapIndexedNotNull { position, index ->
                    val meme =
                        memesById[indexed[index].first.memeId] ?: return@mapIndexedNotNull null
                    MemeSearchResult(
                        meme = mapper.toDomain(meme),
                        searchId = searchId,
                        rank = position + 1,
                        impressionAtMs = impressionAtMs,
                        score = requireNotNull(finalScores[index]),
                        textScore = denseScores[index],
                        bm25Score = bm25Scores[index],
                    )
                }
            lightLog.record(
                "search_impression",
                JSONObject()
                    .put("search_id", searchId)
                    .put("query_text", query)
                    .put("expanded_query", expandedQuery.value)
                    .put("query_expansion_version", expandedQuery.version)
                    .put("model_release_tag", modelPackage.releaseTag)
                    .put("model_package_cache_hit", loaded.cacheHit)
                    .put(
                        "query_embedding_cache_hit",
                        if (symbolQuery) JSONObject.NULL else cachedEmbedding != null,
                    )
                    .put("relevance_filter", relevanceFilterJson(corpusSize, bm25Threshold))
                    .put(
                        "latency_ms",
                        timings.json(
                            packageLoadMs,
                            databaseMs,
                            encodeMs,
                            denseMs,
                            bm25Ms,
                            fusionMs,
                            cacheMs,
                            elapsedMs(totalStartedAt),
                        ),
                    )
                    .put(
                        "candidates",
                        candidatesJson(
                            indexed = indexed,
                            denseScores = denseScores,
                            bm25Scores = bm25Scores,
                            relevanceDecisions = relevanceDecisions,
                            candidateIndexes =
                                diagnosticIndexes(
                                    ranked = ranked,
                                    totalCandidates = indexed.indices,
                                    denseScores = denseScores,
                                    bm25Scores = bm25Scores,
                                    bm25Threshold = bm25Threshold,
                                ),
                            displayedRanks = displayedRanks,
                            normalizedDenseByIndex = normalizedDenseByIndex,
                            normalizedBm25ByIndex = normalizedBm25ByIndex,
                            finalScores = finalScores,
                            denseUsed = !symbolQuery,
                        ),
                    ),
            )
            results.also { results ->
                val elapsedMs =
                    (android.os.SystemClock.elapsedRealtimeNanos() - startedAt) / 1_000_000.0
                AppLogger.ml {
                    "search.done results=${results.size} elapsed_ms=%.2f"
                        .format(java.util.Locale.ROOT, elapsedMs)
                }
            }
        }

    private suspend fun indexDocuments(
        modelPackage: TextModelPackage,
        documents: List<SearchDocument>,
        force: Boolean = false,
        profile: IndexingProfile? = null,
    ): Int {
        val pending =
            documents.filter { document ->
                val text = documentText(document)
                val current = embeddingDao.getByMemeId(document.memeId)
                text.isNotBlank() &&
                    (force ||
                        current?.modelSha256 != modelPackage.modelSha256 ||
                        current.contentFingerprint != fingerprint(text))
            }
        documents
            .filter { documentText(it).isBlank() }
            .forEach { embeddingDao.deleteByMemeId(it.memeId) }
        if (pending.isEmpty()) {
            AppLogger.ml { "index.skip documents=${documents.size}" }
            return 0
        }
        val startedAt = android.os.SystemClock.elapsedRealtimeNanos()
        AppLogger.ml { "index.start pending=${pending.size}" }
        val modelOpenStartedAt = android.os.SystemClock.elapsedRealtimeNanos()
        val textEngine =
            try {
                TextEmbeddingEngine.open(modelPackage)
            } finally {
                profile?.textModelOpenMs = elapsedMs(modelOpenStartedAt)
            }
        textEngine.use { engine ->
            pending.forEach { document ->
                val text = documentText(document)
                val itemStartedAt = android.os.SystemClock.elapsedRealtimeNanos()
                var modelMs: Long? = null
                var databaseWriteMs: Long? = null
                try {
                    val modelStartedAt = android.os.SystemClock.elapsedRealtimeNanos()
                    val embedding =
                        try {
                            engine.encodePassage(text)
                        } finally {
                            modelMs = elapsedMs(modelStartedAt)
                            profile?.textEncoderMs = modelMs
                        }
                    val databaseStartedAt = android.os.SystemClock.elapsedRealtimeNanos()
                    profile?.stage = "database_write"
                    embeddingDao.upsert(
                        TextEmbeddingEntity(
                            memeId = document.memeId,
                            modelSha256 = modelPackage.modelSha256,
                            contentFingerprint = fingerprint(text),
                            embedding = EmbeddingCodec.encode(embedding),
                            indexedAtMillis = System.currentTimeMillis(),
                        )
                    )
                    databaseWriteMs = elapsedMs(databaseStartedAt)
                    profile?.databaseWriteMs = databaseWriteMs
                    if (profile == null)
                        indexingEventLogger.record(
                            memeId = document.memeId,
                            modelPackage = modelPackage,
                            textEncoderMs = modelMs,
                            databaseWriteMs = databaseWriteMs,
                            totalMs = elapsedMs(itemStartedAt),
                            status = "done",
                        )
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    if (profile == null)
                        indexingEventLogger.record(
                            memeId = document.memeId,
                            modelPackage = modelPackage,
                            textEncoderMs = modelMs,
                            databaseWriteMs = databaseWriteMs,
                            totalMs = elapsedMs(itemStartedAt),
                            status = "failed",
                            errorType = error.javaClass.simpleName,
                        )
                    throw error
                }
            }
        }
        val elapsedMs = (android.os.SystemClock.elapsedRealtimeNanos() - startedAt) / 1_000_000.0
        AppLogger.ml {
            "index.done indexed=${pending.size} elapsed_ms=%.2f"
                .format(java.util.Locale.ROOT, elapsedMs)
        }
        return pending.size
    }

    private suspend fun searchDocuments(): List<SearchDocument> {
        val extractedByMeme =
            extractedTextChunkDao.getAll().groupBy(ExtractedTextChunkEntity::memeId)
        return embeddingDao.searchDocuments().map { document ->
            SearchDocument(document, extractedByMeme[document.memeId].orEmpty())
        }
    }

    private fun documentText(document: SearchDocument): String =
        buildList {
                add(document.row.description.trim())
                add(document.row.tags.replace('\u001f', ' ').trim())
                addAll(
                    document.extractedChunks.map(ExtractedTextChunkEntity::text).map(String::trim)
                )
            }
            .filter(String::isNotBlank)
            .joinToString("\n")

    private fun elapsedMs(startedAt: Long): Long =
        (android.os.SystemClock.elapsedRealtimeNanos() - startedAt) / 1_000_000L

    private fun diagnosticIndexes(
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

    private suspend fun candidatesJson(
        indexed: List<Pair<SearchDocument, TextEmbeddingEntity>>,
        denseScores: List<Float>,
        bm25Scores: List<Float>,
        relevanceDecisions: List<SearchRelevanceDecision>,
        candidateIndexes: List<Int>,
        displayedRanks: Map<Int, Int>,
        normalizedDenseByIndex: Map<Int, Float>,
        normalizedBm25ByIndex: Map<Int, Float>,
        finalScores: Map<Int, Float>,
        denseUsed: Boolean,
    ): JSONArray {
        val memesById =
            memeDao
                .getByIds(candidateIndexes.map { index -> indexed[index].first.memeId })
                .associateBy { meme -> meme.id }
        return JSONArray().apply {
            candidateIndexes.forEachIndexed { diagnosticOrder, index ->
                val document = indexed[index].first
                val meme = memesById[document.memeId] ?: return@forEachIndexed
                val displayedRank = displayedRanks[index]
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
                                    if (denseUsed) denseScores[index] else JSONObject.NULL,
                                )
                                .put("bm25_raw", bm25Scores[index])
                                .put(
                                    "text_normalized",
                                    if (denseUsed) normalizedDenseByIndex[index] ?: JSONObject.NULL
                                    else JSONObject.NULL,
                                )
                                .put(
                                    "bm25_normalized",
                                    normalizedBm25ByIndex[index] ?: JSONObject.NULL,
                                )
                                .put("final", finalScores[index] ?: JSONObject.NULL),
                        )
                        .put("relevance", relevanceDecisionJson(relevanceDecisions[index]))
                )
            }
        }
    }

    private class StageTimer {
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

    private class SearchTimings {
        var reused: Boolean? = null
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

    private suspend fun recordEmptySearchImpression(
        query: String,
        modelPackage: TextModelPackage,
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
    ) {
        lightLog.record(
            "search_impression",
            JSONObject()
                .put("search_id", UUID.randomUUID().toString())
                .put("query_text", query)
                .put("expanded_query", expandedQuery.value)
                .put("query_expansion_version", expandedQuery.version)
                .put("model_release_tag", modelPackage.releaseTag)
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
                        null,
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

    private fun fingerprint(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).joinToString(
            ""
        ) {
            "%02x".format(it)
        }

    private fun minMax(scores: List<Float>): List<Float> {
        val min = scores.minOrNull() ?: return emptyList()
        val max = scores.maxOrNull() ?: return emptyList()
        if (max == min) return List(scores.size) { 0f }
        return scores.map { (it - min) / (max - min) }
    }

    private companion object {
        const val MAX_LOGGED_CANDIDATES = 20
    }
}

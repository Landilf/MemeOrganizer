package ru.landilf.memeorganizer.data.storage.repository

import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import org.json.JSONObject
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.core.logging.LightLogStore
import ru.landilf.memeorganizer.data.logging.IndexingEventLogger
import ru.landilf.memeorganizer.data.ml.LocalModelInstaller
import ru.landilf.memeorganizer.data.ml.TextEmbeddingEngine
import ru.landilf.memeorganizer.data.search.LexicalFallback
import ru.landilf.memeorganizer.data.search.QueryEmbeddingCache
import ru.landilf.memeorganizer.data.search.SearchQueryExpansion
import ru.landilf.memeorganizer.data.search.SearchRelevance
import ru.landilf.memeorganizer.data.search.rankSearchResults
import ru.landilf.memeorganizer.data.storage.dao.ExtractedTextChunkDao
import ru.landilf.memeorganizer.data.storage.dao.MemeDao
import ru.landilf.memeorganizer.data.storage.dao.TextEmbeddingDao
import ru.landilf.memeorganizer.data.storage.database.AppDatabase
import ru.landilf.memeorganizer.data.storage.entities.search.ExtractedTextChunkEntity
import ru.landilf.memeorganizer.data.storage.mappers.meme.MemeStorageMapper
import ru.landilf.memeorganizer.domain.model.ml.IndexingProfile
import ru.landilf.memeorganizer.domain.model.search.MemeSearchResult
import ru.landilf.memeorganizer.domain.model.search.SearchPreparation
import ru.landilf.memeorganizer.domain.repository.MemeSearchRepository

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
    indexingEventLogger: IndexingEventLogger,
    private val queryCache: QueryEmbeddingCache,
    private val database: AppDatabase,
) : MemeSearchRepository {
    internal val corpusCache = SearchCorpusCache(database)
    private val diagnostics = SearchDiagnostics(memeDao, lightLog)
    private val indexer = SearchDocumentIndexer(embeddingDao, indexingEventLogger)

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
            corpusCache.enter()
            try {
                warmEncoder()
            } finally {
                corpusCache.leave()
            }
        } finally {
            encoder.leave()
        }
    }

    private suspend fun warmEncoder() {
        val encoder = installer.searchEncoder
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
    }

    override suspend fun reindexAll(): SearchPreparation =
        installer.withModelFiles {
            val modelPackage =
                installer.activePackage() ?: return@withModelFiles SearchPreparation(false, 0)
            val documents = searchDocuments()
            AppLogger.ml { "index.rebuild documents=${documents.size}" }
            SearchPreparation(true, indexer.indexDocuments(modelPackage, documents, force = true))
        }

    override suspend fun indexMeme(memeId: Long, profile: IndexingProfile?): Unit =
        installer.withModelFiles {
            val modelPackage = installer.activePackage() ?: return@withModelFiles
            val row = embeddingDao.searchDocument(memeId) ?: return@withModelFiles
            val document = SearchDocument(row, extractedTextChunkDao.getForMeme(memeId))
            AppLogger.ml { "index.single meme_id=$memeId" }
            indexer.indexDocuments(
                modelPackage = modelPackage,
                documents = listOf(document),
                profile = profile,
            )
        }

    override fun observeNeedsProcessing() =
        database.mediaIndexingDao().observeNeedsProcessing().distinctUntilChanged()

    override suspend fun search(query: String): List<MemeSearchResult> =
        installer.withModelFiles {
            if (query.isBlank()) return@withModelFiles emptyList()
            val totalStartedAt = android.os.SystemClock.elapsedRealtimeNanos()
            val packageLoadStartedAt = android.os.SystemClock.elapsedRealtimeNanos()
            val loaded = installer.loadActivePackage() ?: return@withModelFiles emptyList()
            val modelPackage = loaded.model
            val packageLoadMs = elapsedMs(packageLoadStartedAt)
            val expandedQuery = SearchQueryExpansion.expand(query)
            val timings = SearchTimings()
            val symbolQuery = LexicalFallback.isSymbolQuery(query)
            val corpus = corpusCache.get(modelPackage, timings, symbolQuery) {
                val documents = searchDocuments()
                if (symbolQuery) {
                    // OCR can commit before the worker gets a chance to write the dense vector.
                    val ids = embeddingDao.idsByModel(modelPackage.modelSha256).toHashSet()
                    documents.mapNotNull { document ->
                        if (document.memeId in ids || document.hasOcr(modelPackage.releaseTag)) {
                            IndexedDocument(document, null, modelPackage.dimension)
                        } else null
                    }
                } else {
                    val embeddings =
                        embeddingDao.getByModel(modelPackage.modelSha256).associateBy { it.memeId }
                    documents.mapNotNull { document ->
                        embeddings[document.memeId]?.let {
                            IndexedDocument(document, it.embedding, modelPackage.dimension)
                        }
                    }
                }
            }
            val indexed = corpus.indexed
            val databaseMs = timings.databaseMs
            val corpusSize = indexed.size
            val bm25Threshold = SearchRelevance.bm25Threshold(corpusSize)
            if (indexed.isEmpty()) {
                diagnostics.recordEmptySearchImpression(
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
                    timings = timings,
                )
                return@withModelFiles emptyList()
            }

            val startedAt = android.os.SystemClock.elapsedRealtimeNanos()
            AppLogger.ml { "search.start query_length=${query.length} candidates=${indexed.size}" }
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

            val scores =
                scoreDocuments(
                    corpus,
                    query,
                    expandedQuery.value,
                    queryEmbedding,
                    symbolQuery,
                    timings,
                )

            val relevantIndexes = scores.relevantIndexes
            if (relevantIndexes.isEmpty()) {
                diagnostics.recordEmptySearchImpression(
                    query = query,
                    modelPackage = modelPackage,
                    packageLoadMs = packageLoadMs,
                    packageCacheHit = loaded.cacheHit,
                    databaseMs = databaseMs,
                    modelMs = encodeMs,
                    timings = timings,
                    denseMs = scores.denseMs,
                    bm25Ms = scores.bm25Ms,
                    totalMs = elapsedMs(totalStartedAt),
                    corpusSize = corpusSize,
                    bm25Threshold = bm25Threshold,
                    expandedQuery = expandedQuery,
                    cacheHit = if (symbolQuery) null else cachedEmbedding != null,
                    cacheMs = cacheMs,
                    candidates =
                        diagnostics.candidatesJson(
                            indexed = indexed,
                            denseScores = scores.denseScores,
                            bm25Scores = scores.bm25Scores,
                            relevanceDecisions = scores.relevanceDecisions,
                            candidateIndexes =
                                diagnostics.diagnosticIndexes(
                                    ranked = emptyList(),
                                    totalCandidates = indexed.indices,
                                    denseScores = scores.denseScores,
                                    bm25Scores = scores.bm25Scores,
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
            val ranking =
                rankSearchResults(
                    relevantIndexes,
                    scores.denseScores,
                    scores.bm25Scores,
                    modelPackage.denseWeight,
                    modelPackage.bm25Weight,
                )
            val ranked = ranking.ranked
            val fusionMs = elapsedMs(fusionStartedAt)
            val memesById =
                timings.fetch.measure {
                    memeDao.getByIds(ranked.map { indexed[it].document.memeId }).associateBy { it.id }
                }
            val searchId = UUID.randomUUID().toString()
            val impressionAtMs = System.currentTimeMillis()
            val results =
                ranked.mapIndexedNotNull { position, index ->
                    val meme =
                        memesById[indexed[index].document.memeId] ?: return@mapIndexedNotNull null
                    MemeSearchResult(
                        meme = mapper.toDomain(meme),
                        searchId = searchId,
                        rank = position + 1,
                        impressionAtMs = impressionAtMs,
                        score = requireNotNull(ranking.finalScores[index]),
                        textScore = scores.denseScores[index],
                        bm25Score = scores.bm25Scores[index],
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
                    .put(
                        "relevance_filter",
                        diagnostics.relevanceFilterJson(corpusSize, bm25Threshold),
                    )
                    .put(
                        "latency_ms",
                        timings.json(
                            packageLoadMs,
                            databaseMs,
                            encodeMs,
                            scores.denseMs,
                            scores.bm25Ms,
                            fusionMs,
                            cacheMs,
                            elapsedMs(totalStartedAt),
                        ),
                    )
                    .put(
                        "candidates",
                        diagnostics.candidatesJson(
                            indexed = indexed,
                            denseScores = scores.denseScores,
                            bm25Scores = scores.bm25Scores,
                            relevanceDecisions = scores.relevanceDecisions,
                            candidateIndexes =
                                diagnostics.diagnosticIndexes(
                                    ranked = ranked,
                                    totalCandidates = indexed.indices,
                                    denseScores = scores.denseScores,
                                    bm25Scores = scores.bm25Scores,
                                    bm25Threshold = bm25Threshold,
                                ),
                            displayedRanks = ranking.displayedRanks,
                            normalizedDenseByIndex = ranking.normalizedDenseByIndex,
                            normalizedBm25ByIndex = ranking.normalizedBm25ByIndex,
                            finalScores = ranking.finalScores,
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

    private suspend fun searchDocuments(): List<SearchDocument> {
        val extractedByMeme =
            extractedTextChunkDao.getAll().groupBy(ExtractedTextChunkEntity::memeId)
        return embeddingDao.searchDocuments().map { document ->
            SearchDocument(document, extractedByMeme[document.memeId].orEmpty())
        }
    }
}

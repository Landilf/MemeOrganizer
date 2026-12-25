package ru.landilf.memeorganizer.data.storage.repository

import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.data.logging.IndexingEventLogger
import ru.landilf.memeorganizer.data.ml.TextEmbeddingEngine
import ru.landilf.memeorganizer.data.ml.TextModelPackage
import ru.landilf.memeorganizer.data.search.EmbeddingCodec
import ru.landilf.memeorganizer.data.storage.dao.TextEmbeddingDao
import ru.landilf.memeorganizer.data.storage.entities.search.TextEmbeddingEntity
import ru.landilf.memeorganizer.domain.model.ml.IndexingProfile

internal class SearchDocumentIndexer(
    private val embeddingDao: TextEmbeddingDao,
    private val indexingEventLogger: IndexingEventLogger,
) {
    suspend fun indexDocuments(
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

    private fun fingerprint(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).joinToString(
            ""
        ) {
            "%02x".format(it)
        }
}

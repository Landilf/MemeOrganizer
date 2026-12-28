package ru.landilf.memeorganizer.data.indexing

import android.content.Context
import android.media.MediaMetadataRetriever
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.update
import ru.landilf.memeorganizer.data.storage.dao.MediaIndexingDao
import ru.landilf.memeorganizer.domain.model.ml.EstimateItem
import ru.landilf.memeorganizer.domain.model.ml.EstimateMediaKind
import ru.landilf.memeorganizer.domain.model.ml.EstimateSample

data class IndexingEstimateData(val items: List<EstimateItem>, val samples: List<EstimateSample>)

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class IndexingEstimateSource
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val dao: MediaIndexingDao,
) {
    private data class RunSample(val runId: Long, val sample: EstimateSample)

    private val samples = MutableStateFlow<List<RunSample>>(emptyList())
    private val durations =
        object : LinkedHashMap<String, Long>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?) =
                size > 2048
        }

    val estimates =
        combine(dao.observeEstimateQueue(), samples) { queue, observations ->
                queue to observations
            }
            .mapLatest { (queue, observations) ->
                val runIds = queue.map { it.runId }.toSet()
                IndexingEstimateData(
                    queue.map { row ->
                        currentCoroutineContext().ensureActive()
                        EstimateItem(
                            kind(row.mimeType),
                            duration(row.mimeType, row.storedFileName),
                            row.processingStartedAtMillis,
                        )
                    },
                    observations.filter { it.runId in runIds }.map { it.sample },
                )
            }
            .flowOn(Dispatchers.IO)

    fun record(runId: Long, mimeType: String, storedFileName: String, processingMillis: Long) {
        val sample =
            EstimateSample(kind(mimeType), duration(mimeType, storedFileName), processingMillis)
        samples.update { (it + RunSample(runId, sample)).takeLast(200) }
    }

    private fun duration(mimeType: String, name: String): Long? {
        if (!mimeType.startsWith("video/")) return null
        synchronized(durations) { durations[name] }
            ?.let {
                return it.takeIf { value -> value > 0 }
            }
        val result = run {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(File(context.filesDir, "memes/$name").absolutePath)
                retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()
                    ?.takeIf { it > 0 } ?: -1
            } catch (_: Exception) {
                -1
            } finally {
                runCatching { retriever.release() }
            }
        }
        synchronized(durations) { durations[name] = result }
        return result.takeIf { it > 0 }
    }

    private fun kind(mimeType: String): EstimateMediaKind =
        when {
            mimeType == "image/gif" -> EstimateMediaKind.Gif
            mimeType.startsWith("image/") -> EstimateMediaKind.Image
            mimeType.startsWith("video/") -> EstimateMediaKind.Video
            else -> EstimateMediaKind.Other
        }
}

package ru.landilf.memeorganizer.data.indexing

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.data.logging.IndexingEventLogger
import ru.landilf.memeorganizer.data.ml.LocalModelInstaller
import ru.landilf.memeorganizer.data.storage.dao.MediaIndexingDao
import ru.landilf.memeorganizer.data.storage.dao.MediaIndexingRunDao
import ru.landilf.memeorganizer.data.storage.dao.MemeDao
import ru.landilf.memeorganizer.data.storage.database.AppDatabase
import ru.landilf.memeorganizer.data.storage.entities.search.MediaIndexingEntity
import ru.landilf.memeorganizer.data.thumbnail.ThumbnailCache
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingStatus
import ru.landilf.memeorganizer.domain.repository.AppSettingsRepository
import ru.landilf.memeorganizer.domain.repository.MemeSearchRepository

class MediaIndexingWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val memeId = inputData.getLong(MEME_ID_KEY, INVALID_MEME_ID)
        val runId = inputData.getLong(RUN_ID_KEY, INVALID_RUN_ID)
        AppLogger.ml {
            "media_indexing.work_started meme_id=$memeId run_id=$runId attempt=$runAttemptCount"
        }
        if (memeId == INVALID_MEME_ID || runId == INVALID_RUN_ID) return Result.failure()
        val dependencies =
            EntryPointAccessors.fromApplication(
                applicationContext,
                MediaIndexingWorkerEntryPoint::class.java,
            )
        return dependencies.executionLock().withMemePermit(memeId) {
            dependencies.executionLock().withPermit {
                AppLogger.ml { "media_indexing.work_permit meme_id=$memeId run_id=$runId" }
                dependencies.modelInstaller().withModelFiles {
                    IndexingRunProcessor(dependencies, memeId, runId, id.toString()).process()
                }
            }
        }
    }

    companion object {
        const val MEME_ID_KEY = "meme_id"
        const val RUN_ID_KEY = "run_id"
        private const val INVALID_MEME_ID = -1L
        private const val INVALID_RUN_ID = -1L
    }
}

@Singleton
class IndexingExecutionLock @Inject constructor(private val settings: AppSettingsRepository) {
    private val gate =
        AdjustableConcurrencyGate(settings.observeSettings().map { it.indexingParallelism })
    private val memeLocks = IndexingMemeLocks()

    suspend fun <T> withPermit(block: suspend () -> T): T = gate.withPermit(block)

    internal suspend fun <T> withMemePermit(memeId: Long, block: suspend () -> T): T =
        memeLocks.withPermit(memeId, block)
}

internal class IndexingMemeLocks {
    private val locks = Array(256) { Mutex() }

    suspend fun <T> withPermit(memeId: Long, block: suspend () -> T): T =
        locks[Math.floorMod(memeId.hashCode(), locks.size)].withLock { block() }
}

internal suspend fun recoverInterruptedIndexing(
    dao: MediaIndexingDao,
    current: MediaIndexingEntity,
    now: Long,
): Boolean {
    val runId = current.runId ?: return false
    val startedAt = current.processingStartedAtMillis ?: return false
    if (current.status != MediaIndexingStatus.Running.storageValue) return false
    return dao.resetInterruptedAttempt(
        current.memeId,
        runId,
        MediaIndexingStatus.Running.storageValue,
        MediaIndexingStatus.Pending.storageValue,
        startedAt,
        now,
    ) > 0
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface MediaIndexingWorkerEntryPoint {
    fun database(): AppDatabase

    fun memeDao(): MemeDao

    fun indexingDao(): MediaIndexingDao

    fun indexingRunDao(): MediaIndexingRunDao

    fun modelInstaller(): LocalModelInstaller

    fun searchRepository(): MemeSearchRepository

    fun indexingNotifier(): IndexingNotifier

    fun queueController(): IndexingQueueController

    fun ocrMediaProcessor(): OcrMediaProcessor

    fun asrMediaProcessor(): AsrMediaProcessor

    fun indexingEventLogger(): IndexingEventLogger

    fun thumbnailCache(): ThumbnailCache

    fun executionLock(): IndexingExecutionLock

    fun activeIndexingStages(): ActiveIndexingStages

    fun indexingEstimateSource(): IndexingEstimateSource
}

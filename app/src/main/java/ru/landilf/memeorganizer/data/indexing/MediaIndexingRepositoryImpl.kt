package ru.landilf.memeorganizer.data.indexing

import androidx.room.withTransaction
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.data.ml.LocalModelInstaller
import ru.landilf.memeorganizer.data.storage.dao.MediaIndexingDao
import ru.landilf.memeorganizer.data.storage.dao.MediaIndexingRunDao
import ru.landilf.memeorganizer.data.storage.dao.MemeDao
import ru.landilf.memeorganizer.data.storage.database.AppDatabase
import ru.landilf.memeorganizer.data.storage.entities.search.MediaIndexingEntity
import ru.landilf.memeorganizer.data.storage.entities.search.MediaIndexingRunEntity
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingRun
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingStatus
import ru.landilf.memeorganizer.domain.repository.MediaIndexingRepository
import ru.landilf.memeorganizer.domain.repository.MemeThumbnailRepository

internal const val INDEXING_HISTORY_LIMIT = 100

@Singleton
class MediaIndexingRepositoryImpl
@Inject
constructor(
    private val workScheduler: IndexingWorkScheduler,
    private val indexingDao: MediaIndexingDao,
    private val indexingRunDao: MediaIndexingRunDao,
    private val memeDao: MemeDao,
    private val indexingNotifier: IndexingNotifier,
    private val queueController: IndexingQueueController,
    private val thumbnailRepository: MemeThumbnailRepository,
    private val database: AppDatabase,
    private val modelInstaller: LocalModelInstaller,
) : MediaIndexingRepository {
    private val scheduling = Mutex()

    override suspend fun enqueue(memeId: Long) {
        thumbnailRepository.scheduleMissing()
        scheduleNewRun(listOf(memeId), annotationEdit = true)
    }

    override suspend fun enqueueAll(memeIds: List<Long>): Int {
        thumbnailRepository.scheduleMissing()
        return scheduleNewRun(memeIds)
    }

    internal suspend fun recoverOnStartup() = scheduling.withLock {
        if (queueController.isPaused()) return@withLock
        val active = database.withTransaction {
            indexingDao.getByStatus(MediaIndexingStatus.Pending.storageValue) +
                indexingDao.getByStatus(MediaIndexingStatus.Running.storageValue)
        }.filter { it.runId != null && it.lastError != CANCELLED_REASON }
        if (active.isEmpty()) return@withLock
        if (modelInstaller.activePackage() == null) {
            indexingRunDao.pauseActive(System.currentTimeMillis())
            return@withLock
        }
        indexingRunDao.resumeActive(System.currentTimeMillis())
        workScheduler.reconcile(active)
    }

    override suspend fun resumePending() = scheduling.withLock {
        resumeLocked()
    }

    private suspend fun resumeLocked() {
        if (queueController.isPaused()) return
        if (modelInstaller.activePackage() == null) {
            indexingRunDao.pauseActive(System.currentTimeMillis())
            return
        }
        indexingRunDao.resumeActive(System.currentTimeMillis())
        val pending =
            indexingDao.getByStatus(MediaIndexingStatus.Pending.storageValue).filter {
                it.lastError != CANCELLED_REASON
            }
        pending
            .filter { it.runId != null }
            .forEach { item -> enqueueWork(item.memeId, requireNotNull(item.runId)) }
        scheduleLocked(pending.filter { it.runId == null }.map(MediaIndexingEntity::memeId), false)
    }

    override suspend fun retryFailed(): Int =
        scheduleNewRun(indexingDao.getMemeIdsByStatus(MediaIndexingStatus.Failed.storageValue))

    override suspend fun retryFailed(memeId: Long): Boolean =
        withContext(Dispatchers.IO) {
            val item = indexingDao.getByMemeId(memeId)
            if (item?.status != MediaIndexingStatus.Failed.storageValue) return@withContext false
            scheduleNewRun(listOf(memeId)) > 0
        }

    override suspend fun failureReason(memeId: Long): String? =
        withContext(Dispatchers.IO) {
            indexingDao
                .getByMemeId(memeId)
                ?.takeIf { it.status == MediaIndexingStatus.Failed.storageValue }
                ?.lastError
        }

    private suspend fun queueChange(block: suspend () -> Unit) =
        scheduling.withLock { withContext(Dispatchers.IO) { block() } }

    private suspend fun detachActiveItem(previous: MediaIndexingEntity?, at: Long) {
        if (previous == null) return
        if (
            previous.status == MediaIndexingStatus.Pending.storageValue ||
                previous.status == MediaIndexingStatus.Running.storageValue
        ) {
            previous.runId?.let { indexingRunDao.removePendingItem(it, at) }
        }
    }

    override suspend fun simulateFailureForDebug(memeId: Long) =
        queueChange {
            workScheduler.cancel(memeId)
            database.withTransaction {
                detachActiveItem(indexingDao.getByMemeId(memeId), System.currentTimeMillis())
                indexingDao.upsert(
                    MediaIndexingEntity(
                        memeId = memeId,
                        status = MediaIndexingStatus.Failed.storageValue,
                        attemptCount = DEBUG_FAILURE_ATTEMPTS,
                        lastError = DEBUG_FAILURE_REASON,
                        updatedAtMillis = System.currentTimeMillis(),
                    )
                )
            }
        }

    override suspend fun pauseQueue() =
        queueChange {
            queueController.setPaused(true)
            workScheduler.cancelAll()
            val now = System.currentTimeMillis()
            val scheduledMemeIds =
                (indexingDao.getByStatus(MediaIndexingStatus.Pending.storageValue) +
                        indexingDao.getByStatus(MediaIndexingStatus.Running.storageValue))
                    .map(MediaIndexingEntity::memeId)
            indexingRunDao.pauseActive(now)
            indexingDao.moveRunningToPending(
                runningStatus = MediaIndexingStatus.Running.storageValue,
                pendingStatus = MediaIndexingStatus.Pending.storageValue,
                reason = PAUSED_REASON,
                updatedAtMillis = now,
            )
            workScheduler.cancelAll()
            scheduledMemeIds.forEach { workScheduler.cancel(it) }
            indexingNotifier.clearProgress()
            Unit
        }

    override suspend fun resumeQueue() =
        queueChange {
            queueController.setPaused(false)
            resumeLocked()
        }

    override suspend fun cancelQueue() =
        queueChange {
            val now = System.currentTimeMillis()
            queueController.setPaused(false)
            database.withTransaction {
                indexingDao.cancelActiveRuns(
                    pendingStatus = MediaIndexingStatus.Pending.storageValue,
                    runningStatus = MediaIndexingStatus.Running.storageValue,
                    reason = CANCELLED_REASON,
                    updatedAtMillis = now,
                )
                indexingRunDao.cancelActive(now)
            }
            workScheduler.cancelAll()
            indexingNotifier.clearProgress()
            indexingRunDao.pruneFinished(INDEXING_HISTORY_LIMIT)
            AppLogger.ml { "media_indexing.cancelled" }
        }

    override suspend fun reprocessAll(): Int = scheduleNewRun(memeDao.getAll().map { it.id })

    private suspend fun scheduleNewRun(
        memeIds: List<Long>,
        annotationEdit: Boolean = false,
    ): Int =
        scheduling.withLock {
            scheduleLocked(memeIds, annotationEdit)
        }

    private suspend fun scheduleLocked(memeIds: List<Long>, annotationEdit: Boolean): Int =
        withContext(Dispatchers.IO) {
            val requestedIds = memeIds.distinct()
            if (requestedIds.isEmpty()) return@withContext 0
            val updatedAtMillis = System.currentTimeMillis()
            val queuePaused = queueController.isPaused()
            val waitingForModel = modelInstaller.activePackage() == null
            val scheduled =
                database.withTransaction {
                    val existingIds =
                        memeDao.getByIds(requestedIds)
                            .map { it.id }
                            .toSet()
                    val distinctIds = requestedIds.filter { it in existingIds }
                    if (distinctIds.isEmpty()) return@withTransaction null
                    val runId =
                        indexingRunDao.insert(
                            MediaIndexingRunEntity(
                                startedAtMillis = updatedAtMillis,
                                totalCount = distinctIds.size,
                                pausedAtMillis =
                                    if (queuePaused || waitingForModel) updatedAtMillis else null,
                            )
                        )
                    distinctIds.forEach { memeId ->
                        val previous = indexingDao.getByMemeId(memeId)
                        detachActiveItem(previous, updatedAtMillis)
                        indexingDao.upsert(
                            MediaIndexingEntity(
                                memeId = memeId,
                                status = MediaIndexingStatus.Pending.storageValue,
                                attemptCount = 0,
                                lastError = null,
                                updatedAtMillis = updatedAtMillis,
                                runId = runId,
                                modelReleaseTag =
                                    if (annotationEdit) previous.reusableRelease() else null,
                            )
                        )
                    }
                    runId to distinctIds
                } ?: return@withContext 0
            val (runId, distinctIds) = scheduled
            AppLogger.ml {
                "media_indexing.run_scheduled run_id=$runId count=${distinctIds.size} paused=$queuePaused"
            }
            if (!queuePaused) {
                indexingNotifier.showProgress(completedCount = 0, totalCount = distinctIds.size)
            }
            if (!queuePaused) {
                distinctIds.forEach { memeId -> enqueueWork(memeId, runId) }
            }
            distinctIds.size
        }

    override fun observeStatuses(): Flow<Map<Long, MediaIndexingStatus>> =
        combine(indexingDao.observeAll(), modelInstaller.activeReleaseTag) { entries, activeTag ->
            entries
                .mapNotNull { entry ->
                    MediaIndexingStatus.fromStorageValue(entry.status)?.let { status ->
                        entry.memeId to
                            displayIndexingStatus(status, entry.modelReleaseTag, activeTag)
                    }
                }
                .toMap()
        }

    override fun observeRuns(): Flow<List<MediaIndexingRun>> =
        indexingRunDao.observeRecent(INDEXING_HISTORY_LIMIT).map { runs ->
            runs.map { run ->
                MediaIndexingRun(
                    id = run.id,
                    startedAtMillis = run.startedAtMillis,
                    totalCount = run.totalCount,
                    completedCount = run.completedCount,
                    failedCount = run.failedCount,
                    totalDurationMillis = run.totalDurationMillis,
                    finishedAtMillis = run.finishedAtMillis,
                    cancelledAtMillis = run.cancelledAtMillis,
                    pausedAtMillis = run.pausedAtMillis,
                    totalPausedDurationMillis = run.totalPausedDurationMillis,
                )
            }
        }

    override suspend fun clearFinishedRuns() =
        withContext(Dispatchers.IO) { indexingRunDao.clearFinished() }

    override fun observeQueuePaused(): Flow<Boolean> = queueController.paused

    private fun enqueueWork(memeId: Long, runId: Long) {
        AppLogger.ml { "media_indexing.work_enqueue_requested meme_id=$memeId run_id=$runId" }
        workScheduler.enqueue(memeId, runId)
    }

    companion object {
        fun workName(memeId: Long) = "media_indexing_$memeId"

        const val PAUSED_REASON = "paused"
        const val CANCELLED_REASON = "cancelled"
        const val INDEXING_WORK_TAG = "media_indexing"
        private const val DEBUG_FAILURE_ATTEMPTS = 3
        private const val DEBUG_FAILURE_REASON = "DebugFailure: simulated by developer"
    }
}

internal fun displayIndexingStatus(
    status: MediaIndexingStatus,
    processedTag: String?,
    activeTag: String?,
): MediaIndexingStatus {
    if (status != MediaIndexingStatus.Partial && status != MediaIndexingStatus.Done) return status
    if (processedTag == null) return MediaIndexingStatus.VersionUnknown
    return if (activeTag != null && processedTag != activeTag) MediaIndexingStatus.Outdated
    else status
}

internal fun MediaIndexingEntity?.reusableRelease(): String? =
    when (this?.status) {
        MediaIndexingStatus.Partial.storageValue, MediaIndexingStatus.Done.storageValue ->
            this?.modelReleaseTag
        else -> null
    }

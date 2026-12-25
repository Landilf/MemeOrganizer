package ru.landilf.memeorganizer.data.indexing

import android.content.Context
import androidx.room.withTransaction
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.data.logging.IndexingEventLogger
import ru.landilf.memeorganizer.data.ml.LocalModelInstaller
import ru.landilf.memeorganizer.data.storage.dao.MediaIndexingDao
import ru.landilf.memeorganizer.data.storage.dao.MediaIndexingRunDao
import ru.landilf.memeorganizer.data.storage.dao.MemeDao
import ru.landilf.memeorganizer.data.storage.database.AppDatabase
import ru.landilf.memeorganizer.data.storage.entities.search.MediaIndexingEntity
import ru.landilf.memeorganizer.data.thumbnail.ThumbnailCache
import ru.landilf.memeorganizer.domain.model.ml.AsrIndexingMetrics
import ru.landilf.memeorganizer.domain.model.ml.IndexingProfile
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingStatus
import ru.landilf.memeorganizer.domain.model.ml.OcrProfile
import ru.landilf.memeorganizer.domain.repository.AppSettingsRepository
import ru.landilf.memeorganizer.domain.repository.MemeSearchRepository

private const val MAX_FAILURE_MESSAGE_LENGTH = 200

class MediaIndexingWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val memeId = inputData.getLong(MEME_ID_KEY, INVALID_MEME_ID)
        val runId = inputData.getLong(RUN_ID_KEY, INVALID_RUN_ID)
        AppLogger.ml {
            "media_indexing.work_started meme_id=$memeId run_id=$runId attempt=$runAttemptCount"
        }
        val dependencies =
            EntryPointAccessors.fromApplication(
                applicationContext,
                MediaIndexingWorkerEntryPoint::class.java,
            )
        return dependencies.executionLock().withMemePermit(memeId) {
            dependencies.executionLock().withPermit {
                AppLogger.ml { "media_indexing.work_permit meme_id=$memeId run_id=$runId" }
                dependencies.modelInstaller().withModelFiles { processWork(dependencies) }
            }
        }
    }

    private suspend fun processWork(dependencies: MediaIndexingWorkerEntryPoint): Result {
        val memeId = inputData.getLong(MEME_ID_KEY, INVALID_MEME_ID)
        val runId = inputData.getLong(RUN_ID_KEY, INVALID_RUN_ID)
        if (memeId == INVALID_MEME_ID || runId == INVALID_RUN_ID) return Result.failure()
        val memeDao = dependencies.memeDao()
        val indexingDao = dependencies.indexingDao()
        val indexingRunDao = dependencies.indexingRunDao()
        val queueController = dependencies.queueController()
        val meme = memeDao.getById(memeId)
        if (meme == null) {
            AppLogger.ml {
                "media_indexing.work_skipped meme_id=$memeId run_id=$runId reason=missing_meme"
            }
            indexingDao.deleteByMemeId(memeId)
            return Result.success()
        }
        val current = indexingDao.getByMemeId(memeId)
        if (current == null || current.runId != runId) {
            AppLogger.ml {
                "media_indexing.work_skipped meme_id=$memeId run_id=$runId reason=missing_or_replaced"
            }
            return Result.success()
        }
        if (queueController.isPaused()) {
            AppLogger.ml {
                "media_indexing.work_skipped meme_id=$memeId run_id=$runId reason=paused"
            }
            return Result.success()
        }
        if (recoverInterruptedIndexing(indexingDao, current, System.currentTimeMillis())) {
            AppLogger.ml { "media_indexing.recovered meme_id=$memeId run_id=$runId" }
        }
        runCatching { dependencies.thumbnailCache().ensure(meme) }
        val modelPackage = dependencies.modelInstaller().activePackage()
        if (modelPackage == null) {
            AppLogger.ml { "media_indexing.waiting_for_model meme_id=$memeId" }
            indexingRunDao.pauseActive(System.currentTimeMillis())
            if (
                !queueController.isPaused() && dependencies.modelInstaller().activePackage() != null
            ) {
                indexingRunDao.resumeActive(System.currentTimeMillis())
                return Result.retry()
            }
            return Result.success()
        }
        if (!queueController.isPaused()) indexingRunDao.resumeActive(System.currentTimeMillis())
        val startedAtMillis = System.currentTimeMillis()
        if (
            indexingDao.startIfPending(
                memeId,
                runId,
                MediaIndexingStatus.Pending.storageValue,
                MediaIndexingStatus.Running.storageValue,
                startedAtMillis,
            ) == 0
        ) {
            AppLogger.ml {
                "media_indexing.work_skipped meme_id=$memeId run_id=$runId reason=not_pending"
            }
            return Result.success()
        }
        val profile = IndexingProfile()
        val processingStarted = android.os.SystemClock.elapsedRealtime()
        val stages = dependencies.activeIndexingStages()
        val workerId = id.toString()
        fun setStage(stage: IndexingStage) = stages.set(workerId, memeId, meme.fileName, stage)
        return try {
            notifyRunProgress(dependencies.indexingNotifier(), indexingRunDao, runId)
            // Only annotation edits carry a previously completed release into pending work.
            if (current.modelReleaseTag != modelPackage.releaseTag) {
                setStage(IndexingStage.Ocr)
                if (
                    meme.mimeType.startsWith("image/") ||
                        (meme.mimeType.startsWith("video/") &&
                            modelPackage.components["ocr_det"]?.architecture == "yolo11n-text")
                ) {
                    profile.ocr = OcrProfile()
                    dependencies
                        .ocrMediaProcessor()
                        .process(meme, modelPackage, requireNotNull(profile.ocr))
                } else {
                    dependencies.ocrMediaProcessor().process(meme, modelPackage, OcrProfile())
                }
                profile.stage = "asr"
                if (meme.mimeType.startsWith("video/")) {
                    setStage(IndexingStage.PreparingAudio)
                    profile.asr = AsrIndexingMetrics(runtimeAvailable = false)
                    dependencies
                        .asrMediaProcessor()
                        .process(meme, modelPackage, requireNotNull(profile.asr), ::setStage)
                }
            }
            profile.stage = "text_encode"
            setStage(IndexingStage.IndexingText)
            dependencies.searchRepository().indexMeme(memeId, profile)
            currentCoroutineContext().ensureActive()
            val finishedAtMillis = System.currentTimeMillis()
            val recorded =
                withContext(NonCancellable) {
                    dependencies.database().withTransaction {
                        val updated =
                            indexingDao.finishIfRunning(
                                memeId,
                                runId,
                                MediaIndexingStatus.Running.storageValue,
                                MediaIndexingStatus.Partial.storageValue,
                                current.attemptCount,
                                null,
                                finishedAtMillis,
                                modelPackage.releaseTag.takeIf {
                                    dependencies.modelInstaller().activeReleaseTag.value == it
                                },
                            ) > 0
                        if (updated)
                            indexingRunDao.recordTerminalResult(
                                runId = runId,
                                completedIncrement = 1,
                                failedIncrement = 0,
                                durationMillis = finishedAtMillis - startedAtMillis,
                                finishedAtMillis = finishedAtMillis,
                            )
                        updated
                    }
                }
            if (!recorded) return Result.success()
            withContext(NonCancellable + Dispatchers.IO) {
                runCatching {
                    dependencies
                        .indexingEstimateSource()
                        .record(
                            runId,
                            meme.mimeType,
                            meme.storedFileName,
                            finishedAtMillis - startedAtMillis,
                        )
                }
            }
            indexingRunDao.pruneFinished(INDEXING_HISTORY_LIMIT)
            AppLogger.ml { "media_indexing.partial meme_id=$memeId" }
            if (notifyRunProgress(dependencies.indexingNotifier(), indexingRunDao, runId)) {
                dependencies.indexingNotifier().completed()
            }
            dependencies
                .indexingEventLogger()
                .record(
                    memeId = memeId,
                    modelPackage = modelPackage,
                    textEncoderMs = profile.textEncoderMs,
                    databaseWriteMs = profile.databaseWriteMs,
                    totalMs = android.os.SystemClock.elapsedRealtime() - processingStarted,
                    status = "done",
                    asrMetrics = profile.asr,
                    profile = profile,
                )
            Result.success()
        } catch (error: CancellationException) {
            withContext(NonCancellable + Dispatchers.IO) {
                try {
                    val reset =
                        indexingDao.resetInterruptedAttempt(
                            memeId,
                            runId,
                            MediaIndexingStatus.Running.storageValue,
                            MediaIndexingStatus.Pending.storageValue,
                            startedAtMillis,
                            System.currentTimeMillis(),
                        )
                    if (reset > 0)
                        AppLogger.ml { "media_indexing.interrupted meme_id=$memeId run_id=$runId" }
                } catch (resetError: Exception) {
                    AppLogger.mlError(resetError) {
                        "media_indexing.interrupted_reset.failed meme_id=$memeId run_id=$runId"
                    }
                }
            }
            throw error
        } catch (error: Exception) {
            if (indexingDao.getByMemeId(memeId)?.runId != runId) return Result.success()
            dependencies
                .indexingEventLogger()
                .record(
                    memeId = memeId,
                    modelPackage = modelPackage,
                    textEncoderMs = profile.textEncoderMs,
                    databaseWriteMs = profile.databaseWriteMs,
                    totalMs = android.os.SystemClock.elapsedRealtime() - processingStarted,
                    status = "failed",
                    errorType = error.javaClass.simpleName,
                    asrMetrics = profile.asr,
                    profile = profile,
                )
            // WorkManager also counts process restarts. Only processing failures exhaust retries.
            val attempts = current.attemptCount + 1
            val finalFailure = attempts >= MAX_ATTEMPTS
            val finishedAtMillis = System.currentTimeMillis()
            currentCoroutineContext().ensureActive()
            val recorded =
                withContext(NonCancellable) {
                    dependencies.database().withTransaction {
                        val updated =
                            indexingDao.finishIfRunning(
                                memeId,
                                runId,
                                MediaIndexingStatus.Running.storageValue,
                                if (finalFailure) MediaIndexingStatus.Failed.storageValue
                                else MediaIndexingStatus.Pending.storageValue,
                                attempts,
                                error.toFailureReason(),
                                finishedAtMillis,
                            ) > 0
                        if (updated && finalFailure)
                            indexingRunDao.recordTerminalResult(
                                runId = runId,
                                completedIncrement = 0,
                                failedIncrement = 1,
                                durationMillis = finishedAtMillis - startedAtMillis,
                                finishedAtMillis = finishedAtMillis,
                            )
                        updated
                    }
                }
            if (!recorded) return Result.success()
            if (finalFailure) {
                indexingRunDao.pruneFinished(INDEXING_HISTORY_LIMIT)
            }
            AppLogger.mlError(error) { "media_indexing.failed meme_id=$memeId attempts=$attempts" }
            if (
                finalFailure &&
                    notifyRunProgress(dependencies.indexingNotifier(), indexingRunDao, runId)
            ) {
                dependencies.indexingNotifier().failed()
            }
            if (finalFailure) Result.failure() else Result.retry()
        } finally {
            stages.remove(workerId)
        }
    }

    companion object {
        const val MEME_ID_KEY = "meme_id"
        const val RUN_ID_KEY = "run_id"
        private const val INVALID_MEME_ID = -1L
        private const val INVALID_RUN_ID = -1L
        private const val MAX_ATTEMPTS = 3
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

private suspend fun notifyRunProgress(
    notifier: IndexingNotifier,
    indexingRunDao: MediaIndexingRunDao,
    runId: Long,
): Boolean {
    val run = indexingRunDao.getById(runId) ?: return false
    notifier.showProgress(
        completedCount = run.completedCount + run.failedCount,
        totalCount = run.totalCount,
    )
    return run.finishedAtMillis != null
}

private fun Throwable.toFailureReason(): String = buildString {
    append(javaClass.simpleName)
    message?.take(MAX_FAILURE_MESSAGE_LENGTH)?.takeIf(String::isNotBlank)?.let { detail ->
        append(": ")
        append(detail)
    }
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

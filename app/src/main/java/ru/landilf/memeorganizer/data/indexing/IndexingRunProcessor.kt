package ru.landilf.memeorganizer.data.indexing

import androidx.work.ListenableWorker.Result
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.data.ml.TextModelPackage
import ru.landilf.memeorganizer.data.storage.dao.MediaIndexingRunDao
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeEntity
import ru.landilf.memeorganizer.data.storage.entities.search.MediaIndexingEntity
import ru.landilf.memeorganizer.domain.model.ml.IndexingProfile
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingStatus

internal class IndexingRunProcessor(
    private val dependencies: MediaIndexingWorkerEntryPoint,
    private val memeId: Long,
    private val runId: Long,
    private val workerId: String,
) {
    private val indexingDao = dependencies.indexingDao()
    private val indexingRunDao = dependencies.indexingRunDao()

    suspend fun process(): Result {
        val memeDao = dependencies.memeDao()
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
        ensureThumbnail(meme)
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
        return runAttempt(meme, current, modelPackage, startedAtMillis)
    }

    private suspend fun ensureThumbnail(meme: MemeEntity) {
        try {
            if (!dependencies.thumbnailCache().ensure(meme)) {
                AppLogger.ml { "media_indexing.thumbnail_unavailable meme_id=$memeId" }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            AppLogger.mlError(error) { "media_indexing.thumbnail_failed meme_id=$memeId" }
        }
    }

    private suspend fun runAttempt(
        meme: MemeEntity,
        current: MediaIndexingEntity,
        modelPackage: TextModelPackage,
        startedAtMillis: Long,
    ): Result {
        val profile = IndexingProfile()
        val processingStarted = android.os.SystemClock.elapsedRealtime()
        suspend fun recordAttempt(status: String, errorType: String? = null) {
            dependencies
                .indexingEventLogger()
                .record(
                    memeId = memeId,
                    modelPackage = modelPackage,
                    textEncoderMs = profile.textEncoderMs,
                    databaseWriteMs = profile.databaseWriteMs,
                    totalMs = android.os.SystemClock.elapsedRealtime() - processingStarted,
                    status = status,
                    errorType = errorType,
                    asrMetrics = profile.asr,
                    profile = profile,
                )
        }

        val stages = dependencies.activeIndexingStages()
        fun setStage(stage: IndexingStage) = stages.set(workerId, memeId, meme.fileName, stage)
        return try {
            notifyRunProgress(dependencies.indexingNotifier(), indexingRunDao, runId)
            runIndexingStages(
                dependencies,
                meme,
                current.modelReleaseTag,
                modelPackage,
                profile,
                ::setStage,
            )
            currentCoroutineContext().ensureActive()
            if (!finishSuccess(meme, current, modelPackage, startedAtMillis))
                return Result.success()
            recordAttempt("done")
            Result.success()
        } catch (error: CancellationException) {
            resetInterrupted(startedAtMillis)
            throw error
        } catch (error: Exception) {
            if (indexingDao.getByMemeId(memeId)?.runId != runId) return Result.success()
            recordAttempt("failed", error.javaClass.simpleName)
            finishFailure(current, startedAtMillis, error)
        } finally {
            stages.remove(workerId)
        }
    }

    private suspend fun finishSuccess(
        meme: MemeEntity,
        current: MediaIndexingEntity,
        modelPackage: TextModelPackage,
        startedAtMillis: Long,
    ): Boolean {
        val finishedAtMillis = System.currentTimeMillis()
        val completion =
            IndexingCompletion.success(current.attemptCount, modelPackage.releaseTag) {
                dependencies.modelInstaller().activeReleaseTag.value
            }
        val recorded =
            completion.record(
                dependencies.database(),
                memeId,
                runId,
                startedAtMillis,
                finishedAtMillis,
            )
        if (!recorded) return false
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
        return true
    }

    private suspend fun finishFailure(
        current: MediaIndexingEntity,
        startedAtMillis: Long,
        error: Exception,
    ): Result {
        val completion = IndexingCompletion.failure(current.attemptCount, error)
        val finalFailure = completion.status == MediaIndexingStatus.Failed
        val finishedAtMillis = System.currentTimeMillis()
        currentCoroutineContext().ensureActive()
        val recorded =
            completion.record(
                dependencies.database(),
                memeId,
                runId,
                startedAtMillis,
                finishedAtMillis,
            )
        if (!recorded) return Result.success()
        if (finalFailure) {
            indexingRunDao.pruneFinished(INDEXING_HISTORY_LIMIT)
        }
        AppLogger.mlError(error) {
            "media_indexing.failed meme_id=$memeId attempts=${completion.attempts}"
        }
        if (
            finalFailure &&
                notifyRunProgress(dependencies.indexingNotifier(), indexingRunDao, runId)
        ) {
            dependencies.indexingNotifier().failed()
        }
        return if (finalFailure) Result.failure() else Result.retry()
    }

    private suspend fun resetInterrupted(startedAtMillis: Long) {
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
    }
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

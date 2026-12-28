package ru.landilf.memeorganizer.data.indexing

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.Operation
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.data.storage.entities.search.MediaIndexingEntity

class IndexingWorkScheduler internal constructor(private val workManager: WorkManager) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(WorkManager.getInstance(context))

    // Called on IO while queue changes are serialized. WorkManager may have lost a request
    // between the Room commit and enqueue, or be backing off after a killed process.
    internal fun reconcile(items: List<MediaIndexingEntity>) {
        val work =
            workManager
                .getWorkInfosByTag(MediaIndexingRepositoryImpl.INDEXING_WORK_TAG)
                .get()
                .filterNot { it.state.isFinished }
        val byItem = work.associateBy { info ->
            info.tags.firstOrNull { it.startsWith("item:") }
        }
        for (item in items) {
            val run = item.runId ?: continue
            val existing =
                byItem["item:${item.memeId}"]
                    ?: if (null in byItem) {
                        // Older app versions did not tag work with its item and run.
                        workManager
                            .getWorkInfosForUniqueWork(
                                MediaIndexingRepositoryImpl.workName(item.memeId)
                            )
                            .get()
                            .firstOrNull { !it.state.isFinished }
                    } else null
            val stale = existing?.tags?.any { it.startsWith("run:") && it != "run:$run" } == true
            val decision =
                startupWork(
                    exists = existing != null,
                    staleRun = stale,
                    queued = existing?.state == WorkInfo.State.ENQUEUED,
                    workAttempts = existing?.runAttemptCount ?: 0,
                    processingFailures = item.attemptCount,
                )
            val policy =
                when (decision) {
                    StartupWork.Keep -> continue
                    StartupWork.ScheduleMissing -> ExistingWorkPolicy.KEEP
                    StartupWork.Replace -> ExistingWorkPolicy.REPLACE
                }
            AppLogger.ml {
                "media_indexing.reconcile meme_id=${item.memeId} run_id=$run action=$decision stale=$stale"
            }
            enqueue(item.memeId, run, policy)
        }
    }

    internal fun enqueue(
        memeId: Long,
        runId: Long,
        policy: ExistingWorkPolicy = ExistingWorkPolicy.REPLACE,
    ): Operation =
        workManager.enqueueUniqueWork(
            MediaIndexingRepositoryImpl.workName(memeId),
            policy,
            OneTimeWorkRequestBuilder<MediaIndexingWorker>()
                .setInputData(
                    workDataOf(
                        MediaIndexingWorker.MEME_ID_KEY to memeId,
                        MediaIndexingWorker.RUN_ID_KEY to runId,
                    )
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .addTag("item:$memeId")
                .addTag("run:$runId")
                .addTag(MediaIndexingRepositoryImpl.INDEXING_WORK_TAG)
                .build(),
        )

    internal fun cancel(memeId: Long): Operation =
        workManager.cancelUniqueWork(MediaIndexingRepositoryImpl.workName(memeId))

    internal fun cancelAll(): Operation =
        workManager.cancelAllWorkByTag(MediaIndexingRepositoryImpl.INDEXING_WORK_TAG)
}

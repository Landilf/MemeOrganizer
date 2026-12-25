package ru.landilf.memeorganizer.data.indexing

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.Operation
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject

class IndexingWorkScheduler internal constructor(private val workManager: WorkManager) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(WorkManager.getInstance(context))

    internal fun enqueue(memeId: Long, runId: Long): Operation =
        workManager.enqueueUniqueWork(
            MediaIndexingRepositoryImpl.workName(memeId),
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<MediaIndexingWorker>()
                .setInputData(
                    workDataOf(
                        MediaIndexingWorker.MEME_ID_KEY to memeId,
                        MediaIndexingWorker.RUN_ID_KEY to runId,
                    )
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .addTag(MediaIndexingRepositoryImpl.INDEXING_WORK_TAG)
                .build(),
        )

    internal fun cancel(memeId: Long): Operation =
        workManager.cancelUniqueWork(MediaIndexingRepositoryImpl.workName(memeId))

    internal fun cancelAll(): Operation =
        workManager.cancelAllWorkByTag(MediaIndexingRepositoryImpl.INDEXING_WORK_TAG)
}

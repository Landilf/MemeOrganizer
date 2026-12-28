package ru.landilf.memeorganizer.data.indexing

import android.content.Context
import androidx.work.Configuration
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.WorkManagerTestInitHelper

internal fun indexingTestManager(
    context: Context,
    runWorker: suspend (memeId: Long, runId: Long) -> ListenableWorker.Result,
): WorkManager {
    val factory =
        object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters,
            ): ListenableWorker? {
                if (workerClassName != MediaIndexingWorker::class.java.name) return null
                return object : CoroutineWorker(appContext, workerParameters) {
                    override suspend fun doWork(): Result =
                        runWorker(
                            inputData.getLong(MediaIndexingWorker.MEME_ID_KEY, -1),
                            inputData.getLong(MediaIndexingWorker.RUN_ID_KEY, -1),
                        )
                }
            }
        }
    WorkManagerTestInitHelper.initializeTestWorkManager(
        context,
        Configuration.Builder().setWorkerFactory(factory).build(),
    )
    return WorkManager.getInstance(context)
}

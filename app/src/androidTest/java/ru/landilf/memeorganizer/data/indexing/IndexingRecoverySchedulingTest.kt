package ru.landilf.memeorganizer.data.indexing

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.impl.WorkManagerImpl
import androidx.work.testing.WorkManagerTestInitHelper
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import ru.landilf.memeorganizer.data.storage.database.AppDatabase
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeEntity
import ru.landilf.memeorganizer.data.storage.entities.search.MediaIndexingEntity
import ru.landilf.memeorganizer.data.storage.entities.search.MediaIndexingRunEntity

@RunWith(AndroidJUnit4::class)
class IndexingRecoverySchedulingTest {
    @Suppress("RestrictedApi")
    @Test
    fun scheduledRecoveryCompletesPersistedRunningItemOnce() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "recovery-${UUID.randomUUID()}.db"
        var database = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        val original = WorkManager.getInstance(context) as WorkManagerImpl
        var manager: WorkManager? = null
        try {
            val memeId =
                database
                    .memeDao()
                    .insert(
                        MemeEntity(
                            fileName = "cat",
                            mediaType = "Image",
                            mimeType = "image/png",
                            addedAtMillis = 1,
                            contentHash = "hash",
                            storedFileName = "cat",
                        )
                    )
            val runId =
                database
                    .mediaIndexingRunDao()
                    .insert(MediaIndexingRunEntity(startedAtMillis = 1, totalCount = 1))
            database
                .mediaIndexingDao()
                .upsert(MediaIndexingEntity(memeId, "running", 0, null, 10, runId, 10))
            database.close()
            database = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
            val reopened = database
            val factory =
                object : WorkerFactory() {
                    override fun createWorker(
                        appContext: Context,
                        workerClassName: String,
                        workerParameters: WorkerParameters,
                    ): ListenableWorker? {
                        if (workerClassName != MediaIndexingWorker::class.java.name) return null
                        return object : CoroutineWorker(appContext, workerParameters) {
                            override suspend fun doWork(): Result {
                                val itemId = inputData.getLong(MediaIndexingWorker.MEME_ID_KEY, -1)
                                val currentRun =
                                    inputData.getLong(MediaIndexingWorker.RUN_ID_KEY, -1)
                                val dao = reopened.mediaIndexingDao()
                                val current = dao.getByMemeId(itemId) ?: return Result.failure()
                                if (
                                    current.runId != currentRun ||
                                        !recoverInterruptedIndexing(dao, current, 20)
                                )
                                    return Result.failure()
                                if (
                                    dao.startIfPending(
                                        itemId,
                                        currentRun,
                                        "pending",
                                        "running",
                                        21,
                                    ) != 1
                                )
                                    return Result.failure()
                                reopened.withTransaction {
                                    if (
                                        dao.finishIfRunning(
                                            itemId,
                                            currentRun,
                                            "running",
                                            "partial",
                                            1,
                                            null,
                                            30,
                                        ) > 0
                                    ) {
                                        reopened
                                            .mediaIndexingRunDao()
                                            .recordTerminalResult(currentRun, 1, 0, 9, 30)
                                    }
                                }
                                return Result.success()
                            }
                        }
                    }
                }
            WorkManagerTestInitHelper.initializeTestWorkManager(
                context,
                Configuration.Builder().setWorkerFactory(factory).build(),
            )
            val testManager = WorkManager.getInstance(context)
            manager = testManager
            IndexingWorkScheduler(testManager)
                .enqueue(memeId, runId)
                .result
                .get(10, TimeUnit.SECONDS)
            val infos =
                testManager
                    .getWorkInfosForUniqueWork(MediaIndexingRepositoryImpl.workName(memeId))
                    .get(10, TimeUnit.SECONDS)
            val id = infos.single().id
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (
                System.nanoTime() < deadline &&
                    !requireNotNull(testManager.getWorkInfoById(id).get()).state.isFinished
            ) {
                kotlinx.coroutines.delay(20)
            }
            assertTrue(requireNotNull(testManager.getWorkInfoById(id).get()).state.isFinished)
            assertEquals(
                androidx.work.WorkInfo.State.SUCCEEDED,
                requireNotNull(testManager.getWorkInfoById(id).get()).state,
            )
            assertEquals("partial", database.mediaIndexingDao().getByMemeId(memeId)?.status)
            assertEquals(1, database.mediaIndexingRunDao().getById(runId)?.completedCount)
            assertEquals(30L, database.mediaIndexingRunDao().getById(runId)?.finishedAtMillis)
        } finally {
            manager?.cancelAllWork()?.result?.get(10, TimeUnit.SECONDS)
            WorkManagerImpl.setDelegate(original)
            database.close()
            context.deleteDatabase(name)
        }
    }
}

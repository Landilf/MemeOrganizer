package ru.landilf.memeorganizer.data.indexing

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.impl.WorkManagerImpl
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import ru.landilf.memeorganizer.data.storage.database.AppDatabase
import ru.landilf.memeorganizer.data.storage.entities.search.MediaIndexingEntity
import ru.landilf.memeorganizer.data.storage.entities.search.MediaIndexingRunEntity
import ru.landilf.memeorganizer.fixtures.imageEntity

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
            val memeId = database.memeDao().insert(imageEntity())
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
            val testManager =
                indexingTestManager(context) { itemId, currentRun ->
                    val dao = reopened.mediaIndexingDao()
                    val current =
                        dao.getByMemeId(itemId)
                            ?: return@indexingTestManager ListenableWorker.Result.failure()
                    if (
                        current.runId != currentRun || !recoverInterruptedIndexing(dao, current, 20)
                    ) {
                        return@indexingTestManager ListenableWorker.Result.failure()
                    }
                    if (dao.startIfPending(itemId, currentRun, "pending", "running", 21) != 1) {
                        return@indexingTestManager ListenableWorker.Result.failure()
                    }
                    reopened.withTransaction {
                        val updated =
                            dao.finishIfRunning(
                                itemId,
                                currentRun,
                                "running",
                                "partial",
                                1,
                                null,
                                30,
                            )
                        if (updated > 0) {
                            reopened
                                .mediaIndexingRunDao()
                                .recordTerminalResult(currentRun, 1, 0, 9, 30)
                        }
                    }
                    ListenableWorker.Result.success()
                }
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
                kotlinx.coroutines.delay(20.milliseconds)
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

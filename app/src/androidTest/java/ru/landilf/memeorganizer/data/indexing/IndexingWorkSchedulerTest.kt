package ru.landilf.memeorganizer.data.indexing

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.impl.WorkManagerImpl
import androidx.work.testing.WorkManagerTestInitHelper
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import ru.landilf.memeorganizer.data.storage.entities.search.MediaIndexingEntity

@RunWith(AndroidJUnit4::class)
class IndexingWorkSchedulerTest {
    @Suppress("RestrictedApi")
    @Test
    fun replacementAndCancellationAffectOnlyScheduledIndexingWork() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val original = WorkManager.getInstance(context) as WorkManagerImpl
        val started = LinkedBlockingQueue<Pair<Long, Long>>()
        val stopped = LinkedBlockingQueue<Pair<Long, Long>>()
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
                            val identity =
                                inputData.getLong(MediaIndexingWorker.MEME_ID_KEY, -1) to
                                    inputData.getLong(MediaIndexingWorker.RUN_ID_KEY, -1)
                            started.put(identity)
                            try {
                                awaitCancellation()
                            } finally {
                                stopped.put(identity)
                            }
                        }
                    }
                }
            }
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setWorkerFactory(factory).build(),
        )
        val manager = WorkManager.getInstance(context)
        val scheduler = IndexingWorkScheduler(manager)
        try {
            scheduler.enqueue(41, 101).result.get(10, TimeUnit.SECONDS)
            assertEquals(41L to 101L, started.poll(10, TimeUnit.SECONDS))
            val first =
                manager
                    .getWorkInfosForUniqueWork(MediaIndexingRepositoryImpl.workName(41))
                    .get()
                    .single()
                    .id
            val active = MediaIndexingEntity(41, "running", 0, null, 1, 101)
            repeat(6) { scheduler.reconcile(listOf(active)) }
            assertEquals(WorkInfo.State.RUNNING, manager.getWorkInfoById(first).get()?.state)
            scheduler.enqueue(41, 102).result.get(10, TimeUnit.SECONDS)
            assertEquals(41L to 102L, started.poll(10, TimeUnit.SECONDS))
            val replacement =
                manager
                    .getWorkInfosForUniqueWork(MediaIndexingRepositoryImpl.workName(41))
                    .get()
                    .single { !it.state.isFinished }
                    .id
            assertNotEquals(first, replacement)
            assertEquals(41L to 101L, stopped.poll(10, TimeUnit.SECONDS))

            scheduler.enqueue(42, 103).result.get(10, TimeUnit.SECONDS)
            assertEquals(42L to 103L, started.poll(10, TimeUnit.SECONDS))
            scheduler.cancel(41).result.get(10, TimeUnit.SECONDS)
            assertEquals(
                WorkInfo.State.CANCELLED,
                requireNotNull(manager.getWorkInfoById(replacement).get()).state,
            )
            val second =
                manager
                    .getWorkInfosForUniqueWork(MediaIndexingRepositoryImpl.workName(42))
                    .get()
                    .single()
            assertTrue(!second.state.isFinished)
            scheduler.reconcile(listOf(active.copy(runId = 102)))
            assertEquals(41L to 102L, started.poll(10, TimeUnit.SECONDS))
            scheduler.reconcile(listOf(active.copy(runId = 104)))
            assertEquals(41L to 104L, started.poll(10, TimeUnit.SECONDS))
            scheduler.cancelAll().result.get(10, TimeUnit.SECONDS)
            assertEquals(
                WorkInfo.State.CANCELLED,
                requireNotNull(manager.getWorkInfoById(second.id).get()).state,
            )
        } finally {
            manager.cancelAllWork().result.get(10, TimeUnit.SECONDS)
            WorkManagerImpl.setDelegate(original)
        }
    }
}

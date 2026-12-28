package ru.landilf.memeorganizer.data.indexing

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.impl.WorkManagerImpl
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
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
        // Keep suspended workers reachable until WorkManager cancels them. Otherwise GC can
        // collect the future completer while a worker is waiting only for cancellation.
        val workerGate = CompletableDeferred<Nothing>()
        val manager =
            indexingTestManager(context) { memeId, runId ->
                val identity = memeId to runId
                started.put(identity)
                try {
                    workerGate.await()
                } finally {
                    stopped.put(identity)
                }
            }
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
            assertEquals(41L to 102L, stopped.poll(10, TimeUnit.SECONDS))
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
            try {
                manager.cancelAllWork().result.get(10, TimeUnit.SECONDS)
            } finally {
                workerGate.cancel()
                WorkManagerImpl.setDelegate(original)
            }
        }
    }
}

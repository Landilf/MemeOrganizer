package ru.landilf.memeorganizer.data.storage.database

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import ru.landilf.memeorganizer.data.indexing.recoverInterruptedIndexing
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeEntity
import ru.landilf.memeorganizer.data.storage.entities.search.MediaIndexingEntity
import ru.landilf.memeorganizer.data.storage.entities.search.MediaIndexingRunEntity

@RunWith(AndroidJUnit4::class)
class MediaIndexingRunDaoTest {
    @Test
    fun retryPreservesRunAndDoesNotCountUntilTerminalResult() = runBlocking {
        val database =
            Room.inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext(),
                    AppDatabase::class.java,
                )
                .build()
        try {
            val id =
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
            val runs = database.mediaIndexingRunDao()
            val dao = database.mediaIndexingDao()
            val run = runs.insert(MediaIndexingRunEntity(startedAtMillis = 1, totalCount = 1))
            dao.upsert(MediaIndexingEntity(id, "pending", 0, null, 2, run))
            assertEquals(1, dao.startIfPending(id, run, "pending", "running", 3))
            assertEquals(1, dao.finishIfRunning(id, run, "running", "pending", 1, "temporary", 4))
            assertEquals(1, dao.getByMemeId(id)?.attemptCount)
            assertEquals("temporary", dao.getByMemeId(id)?.lastError)
            assertEquals(0, runs.getById(run)?.failedCount)
            assertNull(runs.getById(run)?.finishedAtMillis)
            assertEquals(1, dao.startIfPending(id, run, "pending", "running", 5))
            assertNull(dao.getByMemeId(id)?.lastError)
            database.withTransaction {
                if (dao.finishIfRunning(id, run, "running", "failed", 2, "permanent", 6) > 0) {
                    runs.recordTerminalResult(run, 0, 1, 1, 6)
                }
            }
            assertEquals("failed", dao.getByMemeId(id)?.status)
            assertEquals(1, runs.getById(run)?.failedCount)
            assertEquals(6L, runs.getById(run)?.finishedAtMillis)
        } finally {
            database.close()
        }
    }

    @Test
    fun runningAttemptRemainsRunningAfterDatabaseReopenUntilExplicitlyReset() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val name = "indexing-running-${UUID.randomUUID()}.db"
        var database = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        try {
            val id =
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
                .upsert(MediaIndexingEntity(id, "running", 0, null, 10, runId, 10))
            database.close()
            database = Room.databaseBuilder(context, AppDatabase::class.java, name).build()

            val dao = database.mediaIndexingDao()
            assertEquals("running", dao.getByMemeId(id)?.status)
            assertEquals(0, dao.startIfPending(id, runId, "pending", "running", 20))
            assertTrue(recoverInterruptedIndexing(dao, requireNotNull(dao.getByMemeId(id)), 21))
            assertEquals(1, dao.startIfPending(id, runId, "pending", "running", 22))
            database.withTransaction {
                if (dao.finishIfRunning(id, runId, "running", "partial", 1, null, 30, "v1") > 0) {
                    database.mediaIndexingRunDao().recordTerminalResult(runId, 1, 0, 8, 30)
                }
            }
            assertFalse(recoverInterruptedIndexing(dao, requireNotNull(dao.getByMemeId(id)), 31))
            assertEquals(0, dao.finishIfRunning(id, runId, "running", "partial", 1, null, 32, "v1"))
            assertEquals(1, database.mediaIndexingRunDao().getById(runId)?.completedCount)
            assertEquals(30L, database.mediaIndexingRunDao().getById(runId)?.finishedAtMillis)
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun cancelOnlyDetachesActiveItemsAndRejectsLateCallbacks() = runBlocking {
        val database =
            Room.inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext(),
                    AppDatabase::class.java,
                )
                .build()
        try {
            val runs = database.mediaIndexingRunDao()
            val indexing = database.mediaIndexingDao()
            val active = runs.insert(MediaIndexingRunEntity(startedAtMillis = 1, totalCount = 3))
            val finished =
                runs.insert(
                    MediaIndexingRunEntity(
                        startedAtMillis = 1,
                        totalCount = 1,
                        finishedAtMillis = 9,
                    )
                )
            suspend fun add(name: String, status: String, run: Long): Long {
                val id =
                    database
                        .memeDao()
                        .insert(
                            MemeEntity(
                                fileName = name,
                                mediaType = "Image",
                                mimeType = "image/png",
                                addedAtMillis = 1,
                                contentHash = name,
                                storedFileName = name,
                            )
                        )
                indexing.upsert(
                    MediaIndexingEntity(
                        id,
                        status,
                        1,
                        null,
                        10,
                        run,
                        if (status == "running") 10 else null,
                    )
                )
                return id
            }
            val pending = add("pending", "pending", active)
            val running = add("running", "running", active)
            val done = add("done", "done", active)
            val historical = add("historical", "pending", finished)

            indexing.cancelActiveRuns("pending", "running", "cancelled", 20)
            runs.cancelActive(20)

            for (id in listOf(pending, running)) {
                val item = requireNotNull(indexing.getByMemeId(id))
                assertEquals("pending", item.status)
                assertEquals("cancelled", item.lastError)
                assertNull(item.runId)
                assertNull(item.processingStartedAtMillis)
                assertEquals(0, indexing.startIfPending(id, active, "pending", "running", 21))
            }
            assertEquals(
                0,
                indexing.finishIfRunning(running, active, "running", "done", 1, null, 21),
            )
            assertEquals("done", indexing.getByMemeId(done)?.status)
            assertEquals(finished, indexing.getByMemeId(historical)?.runId)
            assertNull(runs.getById(finished)?.cancelledAtMillis)
        } finally {
            database.close()
        }
    }

    @Test
    fun duplicateTerminalCallbackCannotCountSameAttemptTwice() = runBlocking {
        val database =
            Room.inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext(),
                    AppDatabase::class.java,
                )
                .build()
        try {
            val id =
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
            val runs = database.mediaIndexingRunDao()
            val indexing = database.mediaIndexingDao()
            val runId = runs.insert(MediaIndexingRunEntity(startedAtMillis = 1, totalCount = 1))
            indexing.upsert(MediaIndexingEntity(id, "running", 0, null, 10, runId, 10))
            suspend fun complete() =
                database.withTransaction {
                    val changed =
                        indexing.finishIfRunning(
                            id,
                            runId,
                            "running",
                            "partial",
                            1,
                            null,
                            20,
                            "v1.0.1-mobile",
                        )
                    if (changed > 0) runs.recordTerminalResult(runId, 1, 0, 10, 20)
                    changed
                }
            assertEquals(1, complete())
            assertEquals(0, complete())
            assertEquals(1, runs.getById(runId)?.completedCount)
            assertEquals(10L, runs.getById(runId)?.totalDurationMillis)
            assertEquals("v1.0.1-mobile", indexing.getByMemeId(id)?.modelReleaseTag)
        } finally {
            database.close()
        }
    }

    @Test
    fun failedTerminalTransactionRollsBackItemAndRunTogether() = runBlocking {
        val database =
            Room.inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext(),
                    AppDatabase::class.java,
                )
                .build()
        try {
            val id =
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
            val runs = database.mediaIndexingRunDao()
            val indexing = database.mediaIndexingDao()
            val runId = runs.insert(MediaIndexingRunEntity(startedAtMillis = 1, totalCount = 1))
            indexing.upsert(MediaIndexingEntity(id, "running", 0, null, 10, runId, 10))
            try {
                database.withTransaction {
                    indexing.finishIfRunning(id, runId, "running", "partial", 1, null, 20)
                    runs.recordTerminalResult(runId, 1, 0, 10, 20)
                    error("simulate transaction failure")
                }
                org.junit.Assert.fail("Expected transaction failure")
            } catch (error: IllegalStateException) {
                assertEquals("simulate transaction failure", error.message)
            }
            assertEquals("running", indexing.getByMemeId(id)?.status)
            assertEquals(0, runs.getById(runId)?.completedCount)
            assertNull(runs.getById(runId)?.finishedAtMillis)
        } finally {
            database.close()
        }
    }

    @Test
    fun pendingAndCancelledItemsSurviveDatabaseReopening() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val name = "indexing-reopen-${UUID.randomUUID()}.db"
        var database = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        try {
            suspend fun meme(name: String): Long =
                database
                    .memeDao()
                    .insert(
                        MemeEntity(
                            fileName = name,
                            mediaType = "Image",
                            mimeType = "image/png",
                            addedAtMillis = 1,
                            contentHash = name,
                            storedFileName = name,
                        )
                    )
            val pending = meme("pending")
            val cancelled = meme("cancelled")
            val runId =
                database
                    .mediaIndexingRunDao()
                    .insert(MediaIndexingRunEntity(startedAtMillis = 1, totalCount = 1))
            database
                .mediaIndexingDao()
                .upsert(MediaIndexingEntity(pending, "pending", 0, null, 2, runId))
            database
                .mediaIndexingDao()
                .upsert(MediaIndexingEntity(cancelled, "pending", 0, "cancelled", 3))
            database.close()
            database = Room.databaseBuilder(context, AppDatabase::class.java, name).build()

            val items = database.mediaIndexingDao().getByStatus("pending").associateBy { it.memeId }
            assertEquals(runId, items.getValue(pending).runId)
            assertNull(items.getValue(pending).lastError)
            assertNull(items.getValue(cancelled).runId)
            assertEquals("cancelled", items.getValue(cancelled).lastError)
            assertNull(database.mediaIndexingRunDao().getById(runId)?.finishedAtMillis)
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun pauseMovesOnlyRunningItemsAndClearsTheirStartTime() = runBlocking {
        val database =
            Room.inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext(),
                    AppDatabase::class.java,
                )
                .build()
        try {
            val dao = database.mediaIndexingDao()
            val runId =
                database
                    .mediaIndexingRunDao()
                    .insert(MediaIndexingRunEntity(startedAtMillis = 1, totalCount = 3))
            suspend fun item(name: String, status: String, started: Long?): Long {
                val id =
                    database
                        .memeDao()
                        .insert(
                            MemeEntity(
                                fileName = name,
                                mediaType = "Image",
                                mimeType = "image/png",
                                addedAtMillis = 1,
                                contentHash = name,
                                storedFileName = name,
                            )
                        )
                dao.upsert(MediaIndexingEntity(id, status, 2, null, 5, runId, started))
                return id
            }
            val running = item("running", "running", 5)
            val pending = item("pending", "pending", null)
            val done = item("done", "done", null)
            dao.moveRunningToPending("running", "pending", "paused", 10)
            val paused = requireNotNull(dao.getByMemeId(running))
            assertEquals("pending", paused.status)
            assertEquals("paused", paused.lastError)
            assertEquals(2, paused.attemptCount)
            assertNull(paused.processingStartedAtMillis)
            assertEquals(runId, paused.runId)
            assertNull(dao.getByMemeId(pending)?.lastError)
            assertEquals("done", dao.getByMemeId(done)?.status)
            assertEquals(0, dao.finishIfRunning(running, runId, "running", "done", 2, null, 11))
            assertEquals(1, dao.startIfPending(running, runId, "pending", "running", 12))
            assertNull(dao.getByMemeId(running)?.lastError)
        } finally {
            database.close()
        }
    }

    @Test
    fun completionOfParallelItemsFinishesRunOnlyAfterLastResult() = runBlocking {
        val database =
            Room.inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext(),
                    AppDatabase::class.java,
                )
                .build()
        try {
            val dao = database.mediaIndexingRunDao()
            val id = dao.insert(MediaIndexingRunEntity(startedAtMillis = 1, totalCount = 3))
            dao.recordTerminalResult(id, 1, 0, 100, 10)
            dao.recordTerminalResult(id, 0, 1, 200, 20)
            assertNull(dao.getById(id)?.finishedAtMillis)
            dao.recordTerminalResult(id, 1, 0, 300, 30)
            val run = requireNotNull(dao.getById(id))
            assertEquals(2, run.completedCount)
            assertEquals(1, run.failedCount)
            assertEquals(600L, run.totalDurationMillis)
            assertEquals(30L, run.finishedAtMillis)
        } finally {
            database.close()
        }
    }

    @Test
    fun cancelledRunCannotBeRevivedByAnOldWorker() = runBlocking {
        val database =
            Room.inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext(),
                    AppDatabase::class.java,
                )
                .build()
        try {
            val memeId =
                database
                    .memeDao()
                    .insert(
                        MemeEntity(
                            fileName = "cat.png",
                            mediaType = "Image",
                            mimeType = "image/png",
                            addedAtMillis = 1,
                            contentHash = "hash",
                            storedFileName = "cat",
                        )
                    )
            val runs = database.mediaIndexingRunDao()
            val indexing = database.mediaIndexingDao()
            val runId = runs.insert(MediaIndexingRunEntity(startedAtMillis = 1, totalCount = 1))
            indexing.upsert(MediaIndexingEntity(memeId, "running", 1, null, 10, runId, 10))
            val oldAttempt = requireNotNull(indexing.getByMemeId(memeId))

            database.withTransaction {
                indexing.cancelActiveRuns("pending", "running", "cancelled", 20)
                runs.cancelActive(20)
            }
            assertEquals(
                0,
                indexing.resetInterruptedAttempt(memeId, runId, "running", "pending", 10, 30),
            )
            assertFalse(recoverInterruptedIndexing(indexing, oldAttempt, 30))
            assertEquals(0, indexing.finishIfRunning(memeId, runId, "running", "done", 1, null, 30))
            val item = requireNotNull(indexing.getByMemeId(memeId))
            assertEquals("pending", item.status)
            assertEquals("cancelled", item.lastError)
            assertNull(item.runId)
            assertNull(item.processingStartedAtMillis)
            assertEquals(20L, runs.getById(runId)?.cancelledAtMillis)
        } finally {
            database.close()
        }
    }

    @Test
    fun recoveryDoesNotReviveAnAlreadyFinishedRun() = runBlocking {
        val database =
            Room.inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext(),
                    AppDatabase::class.java,
                )
                .build()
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
                    .insert(
                        MediaIndexingRunEntity(
                            startedAtMillis = 1,
                            totalCount = 1,
                            finishedAtMillis = 10,
                        )
                    )
            val dao = database.mediaIndexingDao()
            dao.upsert(MediaIndexingEntity(memeId, "running", 1, null, 5, runId, 5))
            assertFalse(
                recoverInterruptedIndexing(dao, requireNotNull(dao.getByMemeId(memeId)), 20)
            )
            assertEquals("running", dao.getByMemeId(memeId)?.status)
            assertEquals(10L, database.mediaIndexingRunDao().getById(runId)?.finishedAtMillis)
        } finally {
            database.close()
        }
    }

    @Test
    fun recoveryIgnoresIncompleteAndReplacedAttempts() = runBlocking {
        val database =
            Room.inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext(),
                    AppDatabase::class.java,
                )
                .build()
        try {
            val id =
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
            val runs = database.mediaIndexingRunDao()
            val oldRun = runs.insert(MediaIndexingRunEntity(startedAtMillis = 1, totalCount = 1))
            val newRun = runs.insert(MediaIndexingRunEntity(startedAtMillis = 2, totalCount = 1))
            val dao = database.mediaIndexingDao()
            val old = MediaIndexingEntity(id, "running", 0, null, 10, oldRun, 10)
            dao.upsert(old)
            assertFalse(recoverInterruptedIndexing(dao, old.copy(runId = null), 20))
            assertFalse(
                recoverInterruptedIndexing(dao, old.copy(processingStartedAtMillis = null), 20)
            )
            assertFalse(recoverInterruptedIndexing(dao, old.copy(status = "pending"), 20))
            dao.upsert(old.copy(runId = newRun, processingStartedAtMillis = 15))
            assertFalse(recoverInterruptedIndexing(dao, old, 20))
            assertEquals(newRun, dao.getByMemeId(id)?.runId)
            assertEquals("running", dao.getByMemeId(id)?.status)
            assertEquals(15L, dao.getByMemeId(id)?.processingStartedAtMillis)
        } finally {
            database.close()
        }
    }

    @Test
    fun replacingRunPreventsOldWorkerFromStartingOrFinishingNewAttempt() = runBlocking {
        val database =
            Room.inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext(),
                    AppDatabase::class.java,
                )
                .build()
        try {
            val id =
                database
                    .memeDao()
                    .insert(
                        MemeEntity(
                            fileName = "cat.png",
                            mediaType = "Image",
                            mimeType = "image/png",
                            addedAtMillis = 1,
                            contentHash = "hash",
                            storedFileName = "cat",
                        )
                    )
            val runs = database.mediaIndexingRunDao()
            val oldRun = runs.insert(MediaIndexingRunEntity(startedAtMillis = 1, totalCount = 1))
            val newRun = runs.insert(MediaIndexingRunEntity(startedAtMillis = 2, totalCount = 1))
            val dao = database.mediaIndexingDao()
            dao.upsert(MediaIndexingEntity(id, "pending", 0, null, 2, newRun))
            assertEquals(0, dao.startIfPending(id, oldRun, "pending", "running", 3))
            assertEquals(1, dao.startIfPending(id, newRun, "pending", "running", 4))
            assertEquals(0, dao.finishIfRunning(id, oldRun, "running", "done", 1, null, 5))
            assertEquals(0, dao.resetInterruptedAttempt(id, oldRun, "running", "pending", 4, 5))
            assertEquals("running", dao.getByMemeId(id)?.status)
            assertEquals(newRun, dao.getByMemeId(id)?.runId)
        } finally {
            database.close()
        }
    }

    @Test
    fun pauseAndResumeOnlyAccountForEachPauseOnce() = runBlocking {
        val database =
            Room.inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext(),
                    AppDatabase::class.java,
                )
                .build()
        try {
            val dao = database.mediaIndexingRunDao()
            val active = dao.insert(MediaIndexingRunEntity(startedAtMillis = 1, totalCount = 2))
            val finished =
                dao.insert(
                    MediaIndexingRunEntity(
                        startedAtMillis = 1,
                        totalCount = 1,
                        finishedAtMillis = 5,
                    )
                )
            dao.pauseActive(10)
            dao.pauseActive(15)
            assertEquals(10L, dao.getById(active)?.pausedAtMillis)
            dao.resumeActive(30)
            dao.resumeActive(40)
            val run = requireNotNull(dao.getById(active))
            assertEquals(20L, run.totalPausedDurationMillis)
            assertNull(run.pausedAtMillis)
            assertEquals(0L, dao.getById(finished)?.totalPausedDurationMillis)
            assertNull(dao.getById(finished)?.pausedAtMillis)
        } finally {
            database.close()
        }
    }

    @Test
    fun removingLastPendingItemFinishesPausedRunAndClosesPause() = runBlocking {
        val database =
            Room.inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext(),
                    AppDatabase::class.java,
                )
                .build()
        try {
            val dao = database.mediaIndexingRunDao()
            val id =
                dao.insert(
                    MediaIndexingRunEntity(
                        startedAtMillis = 1,
                        totalCount = 2,
                        completedCount = 1,
                        pausedAtMillis = 10,
                        totalPausedDurationMillis = 5,
                    )
                )
            dao.removePendingItem(id, 30)
            dao.removePendingItem(id, 40)
            val run = requireNotNull(dao.getById(id))
            assertEquals(1, run.totalCount)
            assertEquals(1, run.completedCount)
            assertEquals(30L, run.finishedAtMillis)
            assertEquals(25L, run.totalPausedDurationMillis)
            assertNull(run.pausedAtMillis)
        } finally {
            database.close()
        }
    }

    @Test
    fun estimateQueueExcludesFinishedRunsAndTerminalItems() = runBlocking {
        val database =
            Room.inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext(),
                    AppDatabase::class.java,
                )
                .build()
        try {
            val dao = database.mediaIndexingDao()
            val runs = database.mediaIndexingRunDao()
            val active = runs.insert(MediaIndexingRunEntity(startedAtMillis = 1, totalCount = 3))
            val finished =
                runs.insert(
                    MediaIndexingRunEntity(
                        startedAtMillis = 1,
                        totalCount = 1,
                        finishedAtMillis = 10,
                    )
                )
            suspend fun add(name: String, status: String, runId: Long, at: Long): Long {
                val id =
                    database
                        .memeDao()
                        .insert(
                            MemeEntity(
                                fileName = name,
                                mediaType = "Image",
                                mimeType = "image/png",
                                addedAtMillis = 1,
                                contentHash = name,
                                storedFileName = name,
                            )
                        )
                dao.upsert(MediaIndexingEntity(id, status, 0, null, at, runId))
                return id
            }
            val later = add("later", "pending", active, 20)
            val earlier = add("earlier", "running", active, 10)
            add("done", "done", active, 1)
            add("finished", "pending", finished, 1)
            assertEquals(listOf(earlier, later), dao.observeEstimateQueue().first().map { it.id })
            assertTrue(dao.getByStatus("pending").any { it.memeId == later })
        } finally {
            database.close()
        }
    }

    @Test
    fun interruptedAttemptReturnsToPendingWithoutOverwritingNewAttempt() = runBlocking {
        val database =
            Room.inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext(),
                    AppDatabase::class.java,
                )
                .build()
        try {
            val id =
                database
                    .memeDao()
                    .insert(
                        MemeEntity(
                            fileName = "cat.png",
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
            val dao = database.mediaIndexingDao()
            dao.upsert(MediaIndexingEntity(id, "running", 0, null, 10, runId, 10))
            val stale = requireNotNull(dao.getByMemeId(id))
            assertEquals(0, dao.resetInterruptedAttempt(id, runId, "running", "pending", 9, 20))
            assertEquals("running", dao.getByMemeId(id)?.status)
            assertEquals(1, dao.resetInterruptedAttempt(id, runId, "running", "pending", 10, 20))
            val reset = requireNotNull(dao.getByMemeId(id))
            assertEquals("pending", reset.status)
            assertNull(reset.processingStartedAtMillis)
            assertEquals(runId, reset.runId)
            assertEquals(1, dao.startIfPending(id, runId, "pending", "running", 21))
            assertFalse(recoverInterruptedIndexing(dao, stale, 22))
            assertEquals(21L, dao.getByMemeId(id)?.processingStartedAtMillis)
        } finally {
            database.close()
        }
    }

    @Test
    fun historyLimitAndClearPreserveActiveRuns() = runBlocking {
        val database =
            Room.inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext(),
                    AppDatabase::class.java,
                )
                .build()
        try {
            val dao = database.mediaIndexingRunDao()
            val activeId = dao.insert(MediaIndexingRunEntity(startedAtMillis = 1, totalCount = 2))
            val completedIds =
                (1..102).map { index ->
                    dao.insert(
                        MediaIndexingRunEntity(
                            startedAtMillis = index.toLong() + 1,
                            totalCount = 1,
                            completedCount = 1,
                            finishedAtMillis = index.toLong() + 2,
                        )
                    )
                }
            dao.pruneFinished(100)
            val runs = dao.observeRecent(100).first()
            assertEquals(101, runs.size)
            assertNotNull(dao.getById(activeId))
            assertNull(dao.getById(completedIds[0]))
            assertNull(dao.getById(completedIds[1]))
            assertNotNull(dao.getById(completedIds[2]))

            dao.clearFinished()
            assertEquals(listOf(activeId), dao.observeRecent(100).first().map { it.id })
        } finally {
            database.close()
        }
    }
}

package ru.landilf.memeorganizer.data.indexing

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import ru.landilf.memeorganizer.data.storage.entities.search.MediaIndexingEntity
import ru.landilf.memeorganizer.data.storage.entities.search.MediaIndexingRunEntity
import ru.landilf.memeorganizer.fixtures.imageEntity
import ru.landilf.memeorganizer.fixtures.withTestDatabase

@RunWith(AndroidJUnit4::class)
class IndexingCompletionRoomTest {
    @Test
    fun staleAndDuplicateResultsCannotAdvanceEitherRun() = runBlocking {
        withTestDatabase { db ->
            val id = db.memeDao().insert(imageEntity())
            val runs = db.mediaIndexingRunDao()
            val old = runs.insert(MediaIndexingRunEntity(startedAtMillis = 1, totalCount = 1))
            val live = runs.insert(MediaIndexingRunEntity(startedAtMillis = 2, totalCount = 1))
            val dao = db.mediaIndexingDao()
            val current = MediaIndexingEntity(id, "running", 1, null, 10, live, 10)
            dao.upsert(current)
            val success = IndexingCompletion.success(1, "v1") { "v1" }
            assertFalse(success.record(db, id, old, 5, 15))
            assertEquals(current, dao.getByMemeId(id))
            assertTrue(success.record(db, id, live, 10, 20))
            assertFalse(success.record(db, id, live, 10, 21))
            assertEquals("partial", dao.getByMemeId(id)?.status)
            assertEquals("v1", dao.getByMemeId(id)?.modelReleaseTag)
            assertNull(runs.getById(old)?.finishedAtMillis)
            val run = requireNotNull(runs.getById(live))
            assertEquals(1, run.completedCount)
            assertEquals(0, run.failedCount)
            assertEquals(10L, run.totalDurationMillis)
            assertEquals(20L, run.finishedAtMillis)
        }
    }

    @Test
    fun onlyTerminalFailureAdvancesRun() = runBlocking {
        withTestDatabase { db ->
            val id = db.memeDao().insert(imageEntity())
            val runs = db.mediaIndexingRunDao()
            val run = runs.insert(MediaIndexingRunEntity(startedAtMillis = 1, totalCount = 1))
            val dao = db.mediaIndexingDao()
            dao.upsert(MediaIndexingEntity(id, "pending", 0, null, 1, run))
            repeat(3) { prior ->
                val start = 10L * (prior + 1)
                assertEquals(1, dao.startIfPending(id, run, "pending", "running", start))
                val row = requireNotNull(dao.getByMemeId(id))
                val failure = IndexingCompletion.failure(row.attemptCount, IllegalStateException())
                assertTrue(failure.record(db, id, run, start, start + 5))
                assertFalse(failure.record(db, id, run, start, start + 6))
                val updated = requireNotNull(dao.getByMemeId(id))
                assertEquals("IllegalStateException", updated.lastError)
                assertEquals(prior + 1, updated.attemptCount)
                val summary = requireNotNull(runs.getById(run))
                assertEquals(0, summary.completedCount)
                if (prior < 2) {
                    assertEquals("pending", updated.status)
                    assertEquals(0, summary.failedCount)
                    assertNull(summary.finishedAtMillis)
                } else {
                    assertEquals("failed", updated.status)
                    assertEquals(1, summary.failedCount)
                    assertEquals(5L, summary.totalDurationMillis)
                    assertEquals(35L, summary.finishedAtMillis)
                }
            }
        }
    }
}

package ru.landilf.memeorganizer.data.storage.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import ru.landilf.memeorganizer.data.storage.entities.search.MediaIndexingRunEntity
import ru.landilf.memeorganizer.data.storage.entities.search.MediaIndexingEntity
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeEntity

@RunWith(AndroidJUnit4::class)
class MediaIndexingRunDaoTest {
    @Test
    fun interruptedAttemptReturnsToPendingWithoutOverwritingNewAttempt() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(), AppDatabase::class.java
        ).build()
        try {
            val id = database.memeDao().insert(MemeEntity(
                fileName = "cat.png", mediaType = "Image", mimeType = "image/png",
                addedAtMillis = 1, contentHash = "hash", storedFileName = "cat"
            ))
            val runId = database.mediaIndexingRunDao().insert(MediaIndexingRunEntity(startedAtMillis = 1, totalCount = 1))
            val dao = database.mediaIndexingDao()
            dao.upsert(MediaIndexingEntity(id, "running", 0, null, 10, runId, 10))
            assertEquals(0, dao.resetInterruptedAttempt(id, runId, "running", "pending", 9, 20))
            assertEquals("running", dao.getByMemeId(id)?.status)
            assertEquals(1, dao.resetInterruptedAttempt(id, runId, "running", "pending", 10, 20))
            val reset = requireNotNull(dao.getByMemeId(id))
            assertEquals("pending", reset.status)
            assertNull(reset.processingStartedAtMillis)
            assertEquals(runId, reset.runId)
        } finally {
            database.close()
        }
    }

    @Test
    fun historyLimitAndClearPreserveActiveRuns() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java
        ).build()
        try {
            val dao = database.mediaIndexingRunDao()
            val activeId = dao.insert(MediaIndexingRunEntity(startedAtMillis = 1, totalCount = 2))
            val completedIds = (1..102).map { index ->
                dao.insert(
                    MediaIndexingRunEntity(
                        startedAtMillis = index.toLong() + 1,
                        totalCount = 1,
                        completedCount = 1,
                        finishedAtMillis = index.toLong() + 2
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

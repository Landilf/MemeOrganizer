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

@RunWith(AndroidJUnit4::class)
class MediaIndexingRunDaoTest {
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

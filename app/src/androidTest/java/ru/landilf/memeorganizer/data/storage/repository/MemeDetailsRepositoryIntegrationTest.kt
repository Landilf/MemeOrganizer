package ru.landilf.memeorganizer.data.storage.repository

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import ru.landilf.memeorganizer.core.logging.LightLogStore
import ru.landilf.memeorganizer.data.storage.database.AppDatabase
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeEntity
import ru.landilf.memeorganizer.data.storage.entities.search.MediaIndexingEntity
import ru.landilf.memeorganizer.data.storage.entities.search.MediaIndexingRunEntity
import ru.landilf.memeorganizer.domain.model.meme.MemeDetails
import ru.landilf.memeorganizer.domain.repository.MemeThumbnailRepository

@RunWith(AndroidJUnit4::class)
class MemeDetailsRepositoryIntegrationTest {
    private lateinit var root: File
    private lateinit var db: AppDatabase
    private lateinit var repository: MemeDetailsRepositoryImpl
    private val deletedThumbnails = mutableListOf<String>()

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        root = File(app.cacheDir, "details-test-${UUID.randomUUID()}").apply { mkdirs() }
        val context =
            object : ContextWrapper(app) {
                override fun getFilesDir() = root
            }
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
        val thumbnails =
            object : MemeThumbnailRepository {
                override suspend fun scheduleMissing() = Unit

                override suspend fun scheduleAfterRestore() = Unit

                override suspend fun delete(storedFileName: String) {
                    deletedThumbnails.add(storedFileName)
                }
            }
        repository =
            MemeDetailsRepositoryImpl(
                context,
                db,
                LightLogStore(context, db.lightLogDao()),
                thumbnails,
            )
    }

    @After
    fun tearDown() {
        db.close()
        root.deleteRecursively()
    }

    private suspend fun insert(name: String): Long {
        File(root, "memes").mkdirs()
        File(root, "memes/$name").writeText(name)
        return db.memeDao()
            .insert(
                MemeEntity(
                    fileName = "$name.png",
                    mediaType = "Image",
                    mimeType = "image/png",
                    addedAtMillis = 1,
                    contentHash = name,
                    storedFileName = name,
                )
            )
    }

    @Test
    fun savingReusesNormalizedTagsAndUpdatesUsage() = runBlocking {
        val first = insert("first")
        val second = insert("second")
        repository.save(first, MemeDetails("один", listOf(" Кот ")))
        repository.save(second, MemeDetails("два", listOf("кот")))
        assertEquals(MemeDetails("два", listOf("Кот")), repository.load(second))
        assertEquals(2, repository.observeTags().first().single { it.name == "Кот" }.usageCount)
        repository.save(first, MemeDetails("новое", emptyList()))
        assertEquals(1, repository.observeTags().first().single { it.name == "Кот" }.usageCount)
    }

    @Test
    fun invalidSavePreservesPreviousDescriptionAndTags() = runBlocking {
        val id = insert("first")
        val original = MemeDetails("исходное", listOf("Кот"))
        repository.save(id, original)
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.save(id, MemeDetails("новое", listOf("кот", " КОТ "))) }
        }
        assertEquals(original, repository.load(id))
    }

    @Test
    fun deletingOneMemeKeepsOtherMediaAndItsDetails() = runBlocking {
        val first = insert("first")
        val second = insert("second")
        repository.save(second, MemeDetails("сохранить", listOf("тег")))
        repository.delete(setOf(first, 99999))
        assertNull(db.memeDao().getById(first))
        assertFalse(File(root, "memes/first").exists())
        assertEquals("second", File(root, "memes/second").readText())
        assertEquals(MemeDetails("сохранить", listOf("тег")), repository.load(second))
        assertEquals(listOf("first"), deletedThumbnails)
    }

    @Test
    fun missingMediaCanStillBeRemovedFromLibrary() = runBlocking {
        val id = insert("missing")
        assertTrue(File(root, "memes/missing").delete())
        repository.delete(setOf(id))
        assertNull(db.memeDao().getById(id))
        assertEquals(listOf("missing"), deletedThumbnails)
    }

    @Test
    fun favoriteAndUsageChangesDoNotAlterOtherMeme() = runBlocking {
        val first = insert("first")
        val second = insert("second")
        repository.setFavorite(first, true)
        repository.markUsed(first)
        repository.markUsed(first)
        val updated = requireNotNull(db.memeDao().getById(first))
        val untouched = requireNotNull(db.memeDao().getById(second))
        assertTrue(updated.isFavorite)
        assertEquals(2L, updated.usageCount)
        assertNotNull(updated.lastUsedAtMillis)
        assertFalse(untouched.isFavorite)
        assertEquals(0L, untouched.usageCount)
        assertNull(untouched.lastUsedAtMillis)
    }

    @Test
    fun deletingRunningMemeKeepsOtherPendingWorkAndReducesRunTotal() = runBlocking {
        val running = insert("running")
        val pending = insert("pending")
        val runs = db.mediaIndexingRunDao()
        val indexing = db.mediaIndexingDao()
        val runId = runs.insert(MediaIndexingRunEntity(startedAtMillis = 1, totalCount = 2))
        indexing.upsert(MediaIndexingEntity(running, "running", 1, null, 10, runId, 10))
        indexing.upsert(MediaIndexingEntity(pending, "pending", 0, null, 11, runId))

        repository.delete(setOf(running))

        assertNull(indexing.getByMemeId(running))
        assertFalse(File(root, "memes/running").exists())
        assertEquals("pending", indexing.getByMemeId(pending)?.status)
        assertEquals(runId, indexing.getByMemeId(pending)?.runId)
        assertEquals(1, runs.getById(runId)?.totalCount)
        assertNull(runs.getById(runId)?.finishedAtMillis)
        assertEquals(0, indexing.finishIfRunning(running, runId, "running", "done", 1, null, 20))
        assertEquals(
            0,
            indexing.resetInterruptedAttempt(running, runId, "running", "pending", 10, 20),
        )
        assertEquals("pending", indexing.getByMemeId(pending)?.status)
    }

    @Test
    fun deletingLastPausedItemFinishesRunWithoutResurrectingIt() = runBlocking {
        val id = insert("paused")
        val runs = db.mediaIndexingRunDao()
        val indexing = db.mediaIndexingDao()
        val runId =
            runs.insert(
                MediaIndexingRunEntity(startedAtMillis = 1, totalCount = 1, pausedAtMillis = 2)
            )
        indexing.upsert(MediaIndexingEntity(id, "pending", 0, "paused", 3, runId))

        repository.delete(setOf(id))
        val run = requireNotNull(runs.getById(runId))
        assertEquals(0, run.totalCount)
        assertNotNull(run.finishedAtMillis)
        assertNull(run.pausedAtMillis)
        assertTrue(run.totalPausedDurationMillis >= 0)
        assertNull(indexing.getByMemeId(id))
        assertEquals(0, indexing.startIfPending(id, runId, "pending", "running", 10))
    }
}

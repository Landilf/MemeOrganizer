package ru.landilf.memeorganizer.data.storage.repository

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import ru.landilf.memeorganizer.core.logging.LightLogStore
import ru.landilf.memeorganizer.data.storage.IndexingInProgress
import ru.landilf.memeorganizer.data.storage.clearSearchData
import ru.landilf.memeorganizer.data.storage.database.AppDatabase
import ru.landilf.memeorganizer.data.storage.entities.search.ExtractedTextChunkEntity
import ru.landilf.memeorganizer.data.storage.entities.search.TextEmbeddingEntity
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeEntity
import ru.landilf.memeorganizer.data.storage.entities.search.MediaIndexingEntity
import ru.landilf.memeorganizer.data.storage.entities.search.MediaIndexingRunEntity
import ru.landilf.memeorganizer.data.thumbnail.ThumbnailCache
import ru.landilf.memeorganizer.di.recoverDeletions
import ru.landilf.memeorganizer.di.repairIndexingRuns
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

    @Test
    fun interruptedDeletionFollowsCommittedDatabaseState() = runBlocking {
        val directory = File(root, "memes")
        val kept = insert("kept")
        val removed = insert("removed")
        assertTrue(File(directory, "kept").renameTo(File(directory, ".delete-id-$kept")))
        assertTrue(File(directory, "removed").renameTo(File(directory, ".delete-id-$removed")))
        db.memeDao().deleteById(removed)
        repeat(2) { recoverDeletions(directory, db.openHelper.writableDatabase) }
        assertEquals("kept", File(directory, "kept").readText())
        assertEquals(listOf("kept"), directory.list()?.toList())
    }

    @Test
    fun repairsLostWorkWithoutClosingLiveRun() = runBlocking {
        val id = insert("cat")
        val runs = db.mediaIndexingRunDao()
        val old = runs.insert(MediaIndexingRunEntity(startedAtMillis = 1, totalCount = 1))
        val live = runs.insert(MediaIndexingRunEntity(startedAtMillis = 2, totalCount = 2))
        db.mediaIndexingDao().upsert(MediaIndexingEntity(id, "pending", 0, null, 2, live))
        repeat(2) { repairIndexingRuns(db.openHelper.writableDatabase, 3) }
        assertEquals(3L, runs.getById(old)?.finishedAtMillis)
        assertNull(runs.getById(live)?.finishedAtMillis)
        assertEquals(1, runs.getById(live)?.totalCount)
    }

    @Test
    fun singleDocumentMatchesCorpus() = runBlocking {
        val id = insert("first")
        insert("second")
        repository.save(id, MemeDetails("cat", listOf("one", "two")))
        val dao = db.textEmbeddingDao()
        assertEquals(dao.searchDocuments().single { it.memeId == id }, dao.searchDocument(id))
        assertNull(dao.searchDocument(-1))
    }

    @Test
    fun concurrentVisibleLoadsRepairCorruptThumbnail() = runBlocking {
        val source = File(root, "image.png")
        val target = File(root, "thumbnail.webp").apply { writeText("broken") }
        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        source.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        bitmap.recycle()
        List(4) { async { ThumbnailCache.loadVisible(source, target, false) } }
            .awaitAll()
            .forEach { image ->
                assertEquals(16, image?.width)
                image?.recycle()
            }
        assertFalse(File(root, ".thumbnail.webp.tmp").exists())
    }

    @Test
    fun searchCleanupRefusesQueuedWorkAndPreservesLibrary() = runBlocking {
        val id = insert("original")
        val details = MemeDetails("Кот", listOf("Окно"))
        repository.save(id, details)
        val vectors = db.textEmbeddingDao()
        val chunks = db.extractedTextChunkDao()
        vectors.upsert(TextEmbeddingEntity(id, "sha", "text", byteArrayOf(1, 2), 1))
        chunks.insertAll(listOf(ExtractedTextChunkEntity(0, id, "ocr", null, "Кот", "v1", 1)))
        val status = MediaIndexingEntity(id, "pending", 0, null, 1, runId = 1)
        db.mediaIndexingDao().upsert(status)
        try {
            db.clearSearchData()
            fail("Queued work must prevent cleanup")
        } catch (_: IndexingInProgress) {
            assertEquals(2L, vectors.payloadBytes())
            assertEquals(6L, chunks.payloadBytes())
        }
        db.mediaIndexingDao().upsert(status.copy(status = "partial"))
        db.clearSearchData()
        assertEquals(0L, vectors.payloadBytes())
        assertEquals(0L, chunks.payloadBytes())
        assertNull(db.mediaIndexingDao().getByMemeId(id))
        assertEquals(details, repository.load(id))
        assertEquals("original", File(root, "memes/original").readText())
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

    @Test
    fun failedOcrReplacementRollsBackDeletion() = runBlocking {
        val id = insert("bracket")
        val dao = db.extractedTextChunkDao()
        val previous = ExtractedTextChunkEntity(1, id, "ocr", null, ")", "v1", 1)
        val audio = previous.copy(id = 2, source = "asr", text = "speech")
        dao.insertAll(listOf(previous, audio))
        try {
            dao.replaceForMemeAndSource(id, "ocr", listOf(previous.copy(id = audio.id)))
            fail("Expected conflicting chunk ID")
        } catch (_: android.database.sqlite.SQLiteConstraintException) {
            assertEquals(listOf(audio, previous), dao.getForMeme(id))
        }
    }
}

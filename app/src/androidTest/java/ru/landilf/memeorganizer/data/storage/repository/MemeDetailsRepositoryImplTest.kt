package ru.landilf.memeorganizer.data.storage.repository

import android.content.Context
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
import ru.landilf.memeorganizer.data.storage.entities.album.AlbumEntity
import ru.landilf.memeorganizer.data.storage.entities.search.MediaIndexingEntity
import ru.landilf.memeorganizer.data.storage.entities.search.MediaIndexingRunEntity
import ru.landilf.memeorganizer.data.storage.mappers.meme.MemeStorageMapper
import ru.landilf.memeorganizer.domain.model.meme.MemeDetails
import ru.landilf.memeorganizer.domain.repository.MemeThumbnailRepository
import ru.landilf.memeorganizer.fixtures.imageEntity
import ru.landilf.memeorganizer.fixtures.testDatabase

@RunWith(AndroidJUnit4::class)
class MemeDetailsRepositoryImplTest {
    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: MemeDetailsRepositoryImpl
    private lateinit var file: File
    private var id: Long = 0

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        database = testDatabase(context)
        repository =
            MemeDetailsRepositoryImpl(
                context,
                database,
                LightLogStore(context, database.lightLogDao()),
                object : MemeThumbnailRepository {
                    override suspend fun scheduleMissing() = Unit

                    override suspend fun scheduleAfterRestore() = Unit

                    override suspend fun delete(storedFileName: String) = Unit
                },
            )
        val directory = File(context.filesDir, "memes").apply { mkdirs() }
        file = File(directory, UUID.randomUUID().toString()).apply { writeText("media") }
        id =
            database.memeDao().insert(imageEntity(fileName = "cat.png", storedFileName = file.name))
    }

    @After
    fun tearDown() {
        database.close()
        file.delete()
    }

    @Test
    fun savesAndReusesTagsAndKeepsUnusedTags() = runBlocking {
        repository.save(id, MemeDetails("Описание", listOf("Кот", "Смешной мем")))
        assertEquals(MemeDetails("Описание", listOf("Кот", "Смешной мем")), repository.load(id))
        repository.save(id, MemeDetails("Новое", listOf(" кот ")))
        assertEquals(MemeDetails("Новое", listOf("Кот")), repository.load(id))
        val tags = repository.observeTags().first().associateBy { it.name }
        assertEquals(1, tags.getValue("Кот").usageCount)
        assertEquals(0, tags.getValue("Смешной мем").usageCount)
    }

    @Test
    fun updatesFavoriteState() = runBlocking {
        repository.setFavorite(id, true)
        assertTrue(requireNotNull(database.memeDao().getById(id)).isFavorite)

        repository.setFavorite(id, false)
        assertFalse(requireNotNull(database.memeDao().getById(id)).isFavorite)
    }

    @Test
    fun trashHidesMediaAndRestoresMetadataAndLinks() = runBlocking {
        val details = MemeDetails("Описание", listOf("Кот"))
        repository.save(id, details)
        repository.setFavorite(id, true)
        val album =
            database
                .albumDao()
                .insert(AlbumEntity(name = "A", normalizedName = "a", createdAtMillis = 1))
        database.albumDao().addMemes(album, setOf(id))
        database.mediaIndexingDao().upsert(MediaIndexingEntity(id, "done", 0, null, 1))
        repository.delete(setOf(id), toTrash = true)
        assertTrue(file.exists())
        assertTrue(database.memeDao().getAll().isEmpty())
        assertTrue(database.memeDao().observeMemes().first().isEmpty())
        assertTrue(database.textEmbeddingDao().searchDocuments().isEmpty())
        assertTrue(database.albumDao().getAllMemeLinks().isEmpty())
        assertNull(database.albumDao().observeAlbums().first().single().coverMemeId)
        assertEquals(0, database.albumDao().observeAlbums().first().single().itemCount)
        assertEquals(0, repository.observeTags().first().single().usageCount)
        assertEquals(id, database.memeDao().observeTrash().first().single().id)

        repository.restore(setOf(id))
        repository.purge(setOf(id))
        assertEquals("media", file.readText())
        assertEquals(details, repository.load(id))
        assertTrue(database.memeDao().getAll().single().isFavorite)
        assertEquals(id, database.albumDao().observeMemes(album).first().single().id)
        assertEquals("done", database.mediaIndexingDao().observeAll().first().single().status)
    }

    @Test
    fun trashExportLookupExcludesRestoredMedia() = runBlocking {
        val trash =
            TrashRepositoryImpl(context, database.memeDao(), MemeStorageMapper(), repository)
        repository.delete(setOf(id), toTrash = true)
        val item = trash.observeTrash().first().single()
        assertEquals(id, item.trashId)
        assertEquals(file.length(), item.bytes)
        assertEquals(file.name, trash.getTrashed(id)?.storedFileName)

        trash.restore(setOf(id))
        assertTrue(trash.observeTrash().first().isEmpty())
        assertNull(trash.getTrashed(id))
        trash.purge(setOf(id))
        assertEquals("media", file.readText())
    }

    @Test
    fun purgeHonorsCutoffAndRemovesPendingWork() = runBlocking {
        database.mediaIndexingDao().upsert(MediaIndexingEntity(id, "pending", 0, null, 1))
        repository.delete(setOf(id), toTrash = true)
        assertNull(database.mediaIndexingDao().getByMemeId(id))
        val at = requireNotNull(database.memeDao().trashed(id)?.trashedAtMillis)
        assertTrue(database.memeDao().expired(at - 1).isEmpty())
        repository.purge(setOf(id), at - 1)
        assertTrue(file.exists())
        repository.purge(setOf(id), at)
        assertFalse(file.exists())
        assertNull(database.memeDao().trashed(id))
    }

    @Test
    fun deletingMemeRemovesCopyAndLinksButKeepsTags() = runBlocking {
        repository.save(id, MemeDetails("", listOf("Кот")))
        repository.delete(setOf(id))
        assertFalse(file.exists())
        assertNull(database.memeDao().getById(id))
        assertEquals(0, repository.observeTags().first().single().usageCount)
    }

    @Test
    fun deletingPendingMemeCompletesRunWhenRemainingItemsAreFinished() = runBlocking {
        val runId =
            database
                .mediaIndexingRunDao()
                .insert(
                    MediaIndexingRunEntity(startedAtMillis = 1, totalCount = 2, completedCount = 1)
                )
        database.mediaIndexingDao().upsert(MediaIndexingEntity(id, "pending", 0, null, 1, runId))

        repository.delete(setOf(id))

        val run = requireNotNull(database.mediaIndexingRunDao().getById(runId))
        assertEquals(1, run.totalCount)
        assertEquals(1, run.completedCount)
        assertNotNull(run.finishedAtMillis)
        assertNull(database.mediaIndexingDao().getByMemeId(id))
    }

    @Test
    fun deletingCompletedMemeDoesNotChangeRunTotals() = runBlocking {
        val runId =
            database
                .mediaIndexingRunDao()
                .insert(
                    MediaIndexingRunEntity(startedAtMillis = 1, totalCount = 2, completedCount = 1)
                )
        database.mediaIndexingDao().upsert(MediaIndexingEntity(id, "partial", 0, null, 1, runId))

        repository.delete(setOf(id))

        val run = requireNotNull(database.mediaIndexingRunDao().getById(runId))
        assertEquals(2, run.totalCount)
        assertNull(run.finishedAtMillis)
    }
}

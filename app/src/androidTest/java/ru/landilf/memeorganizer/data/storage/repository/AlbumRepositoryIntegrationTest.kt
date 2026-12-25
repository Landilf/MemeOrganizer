package ru.landilf.memeorganizer.data.storage.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import ru.landilf.memeorganizer.data.storage.database.AppDatabase
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeEntity
import ru.landilf.memeorganizer.data.storage.mappers.album.AlbumStorageMapper
import ru.landilf.memeorganizer.data.storage.mappers.meme.MemeStorageMapper

@RunWith(AndroidJUnit4::class)
class AlbumRepositoryIntegrationTest {
    private lateinit var db: AppDatabase
    private lateinit var repository: AlbumRepositoryImpl

    @Before
    fun setUp() {
        db =
            Room.inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext<Context>(),
                    AppDatabase::class.java,
                )
                .build()
        repository = AlbumRepositoryImpl(db.albumDao(), AlbumStorageMapper(), MemeStorageMapper())
    }

    @After fun tearDown() = db.close()

    private suspend fun meme(name: String, added: Long): Long =
        db.memeDao()
            .insert(
                MemeEntity(
                    fileName = "$name.png",
                    mediaType = "Image",
                    mimeType = "image/png",
                    addedAtMillis = added,
                    contentHash = name,
                    storedFileName = name,
                )
            )

    @Test
    fun duplicateNamesAreRejectedAfterNormalization() = runBlocking {
        assertTrue(repository.create("Кот"))
        assertFalse(repository.create(" кот "))
        assertEquals(listOf("Кот"), repository.observeAlbums().first().map { it.name })
    }

    @Test
    fun addingDuplicateLinksDoesNotDuplicateMemesAndCoverTracksRemoval() = runBlocking {
        repository.create("Album")
        val album = db.albumDao().getAll().single().id
        val first = meme("first", 10)
        val second = meme("second", 20)
        repository.addMemes(album, setOf(first))
        repository.addMemes(album, setOf(first, second))
        assertEquals(listOf(second, first), repository.observeMemes(album).first().map { it.id })
        assertEquals(second, repository.observeAlbums().first().single().coverMemeId)

        repository.removeMemes(album, setOf(second))
        assertEquals(listOf(first), repository.observeMemes(album).first().map { it.id })
        assertEquals(first, repository.observeAlbums().first().single().coverMemeId)
        assertEquals(2, db.memeDao().getAll().size)
    }

    @Test
    fun deletingAlbumRemovesLinksButPreservesLibraryMedia() = runBlocking {
        repository.create("Album")
        val album = db.albumDao().getAll().single().id
        val id = meme("first", 1)
        repository.addMemes(album, setOf(id))
        repository.delete(album)
        assertTrue(db.albumDao().getAllMemeLinks().isEmpty())
        assertNotNull(db.memeDao().getById(id))
        assertTrue(repository.observeAlbums().first().isEmpty())
    }

    @Test
    fun renamingMissingAlbumReportsFailure() = runBlocking {
        assertFalse(repository.rename(42, "New name"))
    }

    @Test
    fun largeSelectionsAreReadAndRemovedAcrossBatchBoundaries() = runBlocking {
        repository.create("Batch")
        val album = db.albumDao().getAll().single().id
        val ids = (1..1005).map { meme("item$it", it.toLong()) }
        repository.addMemes(album, ids.toSet())
        val rows = db.memeDao().getByIds(ids + ids.first())
        assertEquals(ids.sorted(), rows.map { it.id }.sorted())
        repository.removeMemes(album, ids.dropLast(1).toSet())
        assertEquals(ids.last(), repository.observeMemes(album).first().single().id)
        assertEquals(ids.size, db.memeDao().getAll().size)
    }
}

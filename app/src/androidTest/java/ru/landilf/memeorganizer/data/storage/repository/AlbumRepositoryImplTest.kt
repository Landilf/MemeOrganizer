package ru.landilf.memeorganizer.data.storage.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import ru.landilf.memeorganizer.data.storage.database.AppDatabase
import ru.landilf.memeorganizer.data.storage.entities.album.AlbumEntity
import ru.landilf.memeorganizer.data.storage.mappers.album.AlbumStorageMapper
import ru.landilf.memeorganizer.data.storage.mappers.meme.MemeStorageMapper
import ru.landilf.memeorganizer.fixtures.imageEntity
import ru.landilf.memeorganizer.fixtures.testDatabase

@RunWith(AndroidJUnit4::class)
class AlbumRepositoryImplTest {
    private lateinit var database: AppDatabase
    private lateinit var repository: AlbumRepositoryImpl

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = testDatabase(context)
        repository =
            AlbumRepositoryImpl(database.albumDao(), AlbumStorageMapper(), MemeStorageMapper())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun createsAlbumsAndRejectsNormalizedDuplicate() = runBlocking {
        assertTrue(repository.create("Коты"))
        assertFalse(repository.create("  коты  "))

        val albums = repository.observeAlbums().first()
        assertEquals(listOf("Коты"), albums.map { it.name })
    }

    @Test
    fun addsMemesToAlbumAndIgnoresExistingLinks() = runBlocking {
        val albumId =
            database
                .albumDao()
                .insert(AlbumEntity(name = "Коты", normalizedName = "коты", createdAtMillis = 123))
        val memeId =
            database
                .memeDao()
                .insert(
                    imageEntity(
                        fileName = "cat.png",
                        addedAtMillis = 456,
                        contentHash = "cat-hash",
                        storedFileName = "cat-file",
                    )
                )

        repository.addMemes(albumId, setOf(memeId))
        repository.addMemes(albumId, setOf(memeId))

        assertEquals(listOf(memeId), repository.observeMemes(albumId).first().map { it.id })
    }
}

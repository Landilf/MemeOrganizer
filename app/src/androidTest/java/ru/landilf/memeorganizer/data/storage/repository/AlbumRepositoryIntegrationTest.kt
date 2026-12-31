package ru.landilf.memeorganizer.data.storage.repository

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import ru.landilf.memeorganizer.data.storage.database.AppDatabase
import ru.landilf.memeorganizer.data.storage.mappers.album.AlbumStorageMapper
import ru.landilf.memeorganizer.data.storage.mappers.meme.MemeStorageMapper
import ru.landilf.memeorganizer.fixtures.imageEntity
import ru.landilf.memeorganizer.fixtures.testDatabase

@RunWith(AndroidJUnit4::class)
class AlbumRepositoryIntegrationTest {
    private lateinit var db: AppDatabase
    private lateinit var repository: AlbumRepositoryImpl

    @Before
    fun setUp() {
        db = testDatabase()
        repository = AlbumRepositoryImpl(db.albumDao(), AlbumStorageMapper(), MemeStorageMapper())
    }

    @After fun tearDown() = db.close()

    private suspend fun meme(name: String, added: Long): Long =
        db.memeDao()
            .insert(
                imageEntity(
                    fileName = "$name.png",
                    addedAtMillis = added,
                    contentHash = name,
                    storedFileName = name,
                )
            )

    @Test
    fun homeVisibilityFollowsAllMembershipsWithoutRemovingMedia() = runBlocking {
        val id = meme("one", 1)
        suspend fun hidden() = db.memeDao().observeMemes().first().single().hiddenFromHome
        repository.create("A", setOf(id))
        repository.create("B", setOf(id), hideFromHome = true)
        val albums = repository.observeAlbums().first().associateBy { it.name }
        val a = albums.getValue("A").id
        val b = albums.getValue("B").id
        assertTrue(albums.getValue("B").hideFromHome)
        assertTrue(hidden())
        assertTrue(repository.edit(a, "A", true))
        repository.removeMemes(b, setOf(id))
        assertTrue(hidden())
        assertTrue(repository.edit(a, "A", false))
        assertFalse(hidden())
        repository.addMemes(b, setOf(id))
        assertTrue(hidden())
        repository.delete(setOf(b))
        assertFalse(hidden())
        assertEquals(id, repository.observeMemes(a).first().single().id)
    }

    @Test
    fun creationLinksSelectionAndDuplicateDoesNotChangeExistingAlbum() = runBlocking {
        val first = meme("first", 10)
        val second = meme("second", 20)
        val other = meme("other", 30)
        assertTrue(repository.create("Коты", setOf(first, second)))
        assertFalse(repository.create(" коты ", setOf(other)))
        val album = repository.observeAlbums().first().single()
        assertEquals(second, album.coverMemeId)
        assertEquals(2, album.itemCount)
        assertEquals(listOf(second, first), repository.observeMemes(album.id).first().map { it.id })
    }

    @Test
    fun missingMemeRollsBackAlbumAndAllLinks() = runBlocking {
        val existing = meme("first", 1)
        try {
            repository.create("Коты", setOf(existing, existing + 1))
            fail("Expected a foreign key violation")
        } catch (_: android.database.sqlite.SQLiteConstraintException) {
            assertTrue(db.albumDao().getAll().isEmpty())
            assertTrue(db.albumDao().getAllMemeLinks().isEmpty())
            assertNotNull(db.memeDao().getById(existing))
        }
    }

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
        repository.delete(setOf(album))
        assertTrue(db.albumDao().getAllMemeLinks().isEmpty())
        assertNotNull(db.memeDao().getById(id))
        assertTrue(repository.observeAlbums().first().isEmpty())
    }

    @Test
    fun deletingMultipleAlbumsKeepsSharedMemesAndUnselectedAlbums() = runBlocking {
        val shared = meme("shared", 1)
        val other = meme("other", 2)
        repository.create("First", setOf(shared))
        repository.create("Second", setOf(shared, other))
        repository.create("Keep", setOf(shared))
        val ids = repository.observeAlbums().first().associate { it.name to it.id }
        val selected = setOf(ids.getValue("First"), ids.getValue("Second"))
        val members = repository.observeMemeIds(selected).first()
        assertEquals(listOf(shared), members[ids.getValue("First")])
        assertEquals(setOf(shared, other), members.getValue(ids.getValue("Second")).toSet())
        repository.delete(selected)
        assertEquals("Keep", repository.observeAlbums().first().single().name)
        assertEquals(shared, repository.observeMemes(ids.getValue("Keep")).first().single().id)
        assertEquals(2, db.memeDao().getAll().size)
    }

    @Test
    fun renamingMissingAlbumReportsFailure() = runBlocking {
        assertFalse(repository.edit(42, "New name", false))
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

package ru.landilf.memeorganizer.domain.usecase.album

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import ru.landilf.memeorganizer.domain.model.album.Album
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.repository.AlbumRepository

class AlbumUseCasesTest {
    @Test
    fun `create trims the name and forwards the selected memes together`() = runTest {
        val repository = FakeAlbumRepository()
        val ids = setOf(3L, 8L)
        CreateAlbumUseCase(repository)("  Реакции  ", ids)
        assertEquals("Реакции" to ids, repository.created)
    }

    @Test
    fun `create without selection still creates an empty album`() = runTest {
        val repository = FakeAlbumRepository()
        CreateAlbumUseCase(repository)("Коты")
        assertEquals("Коты" to emptySet<Long>(), repository.created)
    }

    @Test
    fun `blank album name leaves the selection unsaved`() = runTest {
        val repository = FakeAlbumRepository()
        try {
            CreateAlbumUseCase(repository)("  ", setOf(3L))
            fail("Expected blank album name to be rejected")
        } catch (_: IllegalArgumentException) {
            assertNull(repository.created)
        }
    }

    @Test
    fun `edit trims a valid album name`() = runTest {
        val repository = FakeAlbumRepository()

        val edited = EditAlbumUseCase(repository)(12L, "  Реакции  ", true)

        assertEquals(true, edited)
        assertEquals(Triple(12L, "Реакции", true), repository.edited)
    }

    @Test
    fun `edit rejects a blank album name`() = runTest {
        try {
            EditAlbumUseCase(FakeAlbumRepository())(12L, "  ", false)
            fail("Expected blank album name to be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }

    @Test
    fun `remove use case delegates selected meme ids`() = runTest {
        val repository = FakeAlbumRepository()

        RemoveMemesFromAlbumUseCase(repository)(4L, setOf(3L, 8L))

        assertEquals(4L to setOf(3L, 8L), repository.removed)
    }

    @Test
    fun `delete use case delegates all selected album ids`() = runTest {
        val repository = FakeAlbumRepository()

        DeleteAlbumUseCase(repository)(setOf(7L, 8L))

        assertEquals(setOf(7L, 8L), repository.deletedAlbumIds)
    }

    private class FakeAlbumRepository : AlbumRepository {
        var created: Pair<String, Set<Long>>? = null
        var edited: Triple<Long, String, Boolean>? = null
        var removed: Pair<Long, Set<Long>>? = null
        var deletedAlbumIds = emptySet<Long>()

        override fun observeAlbums(): Flow<List<Album>> = emptyFlow()

        override fun observeMemes(albumId: Long): Flow<List<Meme>> = emptyFlow()

        override suspend fun create(
            name: String,
            memeIds: Set<Long>,
            hideFromHome: Boolean,
        ): Boolean {
            created = name to memeIds
            return true
        }

        override suspend fun edit(albumId: Long, name: String, hideFromHome: Boolean): Boolean {
            edited = Triple(albumId, name, hideFromHome)
            return true
        }

        override fun observeMemeIds(albumIds: Set<Long>): Flow<Map<Long, List<Long>>> = emptyFlow()

        override suspend fun delete(albumIds: Set<Long>) {
            deletedAlbumIds = albumIds
        }

        override suspend fun addMemes(albumId: Long, memeIds: Set<Long>) = Unit

        override suspend fun removeMemes(albumId: Long, memeIds: Set<Long>) {
            removed = albumId to memeIds
        }
    }
}

package ru.landilf.memeorganizer.presentation.media

import android.net.Uri
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import ru.landilf.memeorganizer.domain.model.importing.MediaItem
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.repository.DeviceMediaRepository
import ru.landilf.memeorganizer.domain.repository.MemeExportRepository
import ru.landilf.memeorganizer.domain.repository.TrashRepository
import ru.landilf.memeorganizer.fixtures.MainDispatcherRule

class MediaBrowserViewModelTest {
    @get:Rule val mainDispatcher = MainDispatcherRule()
    private val first = MediaItem("a", "first", "image/png", 1, 1)
    private val second = first.copy(uri = "b", name = "second")

    @Test
    fun readingAlbumsPreservesSelectionPagingAndPublishedSnapshots() = runTest {
        val nextRequested = CompletableDeferred<Unit>()
        val allowLast = CompletableDeferred<Unit>()
        val done = CompletableDeferred<Unit>()
        val media =
            object : DeviceMediaRepository {
                override suspend fun browse(
                    album: String?,
                    albumsOnly: Boolean,
                    scan: Boolean,
                    page: suspend (List<MediaItem>, Boolean, Int) -> Unit,
                ) {
                    if (albumsOnly) {
                        check(album == null && !scan)
                        page(listOf(second), true, 0)
                        return
                    }
                    page(listOf(first), false, 0)
                    nextRequested.complete(Unit)
                    allowLast.await()
                    page(listOf(second), true, 1)
                    done.complete(Unit)
                }
            }
        val trash =
            object : TrashRepository {
                override fun observeTrash() = flowOf(listOf(second))
                override suspend fun getTrashed(id: Long) = error("Unexpected lookup")
                override suspend fun restore(ids: Set<Long>) = error("Unexpected restore")
                override suspend fun purge(ids: Set<Long>) = error("Unexpected purge")
            }
        val exporter =
            object : MemeExportRepository {
                override suspend fun export(meme: Meme, destination: Uri) = error("Unexpected export")
            }
        val vm = MediaBrowserViewModel(media, trash, exporter)
        vm.load(BrowserMode.Gallery)
        vm.nextPage()
        nextRequested.await()
        val snapshot = vm.items
        assertTrue(vm.more)
        vm.toggle(first)
        assertEquals(listOf(second), vm.readAlbumCovers())
        assertEquals(listOf(first), vm.items)
        assertEquals(setOf(first.uri), vm.selected.keys)
        assertTrue(vm.more)
        allowLast.complete(Unit)
        done.await()
        assertFalse(vm.more)
        assertEquals(1, vm.skipped)
        val both = vm.items
        assertEquals(listOf(first, second), both)
        vm.toggle(second)
        vm.load(BrowserMode.Trash)
        testScheduler.runCurrent()
        assertEquals(listOf(second), vm.items)
        assertEquals(setOf(second.uri), vm.selected.keys)
        assertEquals(listOf(first), snapshot)
        assertEquals(listOf(first, second), both)
    }
}

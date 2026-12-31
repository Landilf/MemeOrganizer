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

    private fun browser(media: DeviceMediaRepository): MediaBrowserViewModel {
        val trash =
            object : TrashRepository {
                override fun observeTrash() = flowOf(listOf(second))

                override suspend fun getTrashed(id: Long) = error("Unexpected lookup")

                override suspend fun restore(ids: Set<Long>) = error("Unexpected restore")

                override suspend fun purge(ids: Set<Long>) = error("Unexpected purge")
            }
        val exporter =
            object : MemeExportRepository {
                override suspend fun export(meme: Meme, destination: Uri) =
                    error("Unexpected export")
            }
        return MediaBrowserViewModel(media, trash, exporter)
    }

    @Test
    fun groupSelectionReadsEveryPageAndPreservesOtherAlbumsOnRemovalOrFailure() = runTest {
        val a = first.copy(album = "one")
        val b = second.copy(album = "one")
        val c = first.copy(uri = "c", album = "two")
        val media =
            object : DeviceMediaRepository {
                override suspend fun browse(
                    album: String?,
                    albumsOnly: Boolean,
                    scan: Boolean,
                    page: suspend (List<MediaItem>, Boolean, Int) -> Unit,
                ) {
                    check(!albumsOnly && !scan)
                    if (album == "two") {
                        page(listOf(c), true, 0)
                        return
                    }
                    page(listOf(a), false, 0)
                    if (album == "broken") error("Read failed")
                    if (album == "slow") kotlinx.coroutines.awaitCancellation()
                    page(if (album == null) listOf(b, c) else listOf(b), true, 0)
                }
            }
        val vm = browser(media)
        vm.selectGroup("two", toggle = true)!!.join()
        vm.selectGroup("one", toggle = true)!!.join()
        assertEquals(setOf("a", "b", "c"), vm.selected.keys)
        vm.selectGroup("one", toggle = true)!!.join()
        assertEquals(setOf("c"), vm.selected.keys)
        assertEquals(setOf("two"), vm.selectedAlbums)
        assertNull(vm.selectGroup(null))
        vm.selectGroup("broken", toggle = true)!!.join()
        assertEquals(setOf("c"), vm.selected.keys)
        assertNotEquals(0, vm.notice)
        assertFalse(vm.busy)
        vm.selectGroup("two", toggle = true)!!.join()
        assertTrue(vm.selected.isEmpty())
        assertTrue(vm.selectedAlbums.isEmpty())
        vm.selectGroup(null)!!.join()
        assertEquals(setOf("a", "b", "c"), vm.selected.keys)
        assertNull(vm.selectGroup("one", toggle = true))
        vm.selectGroup(null)!!.join()
        assertEquals(setOf("a", "b", "c"), vm.selected.keys)
        assertTrue(vm.items.isEmpty())
        vm.clearSelection()
        vm.selectGroup("one", toggle = true)!!.join()
        val pending = requireNotNull(vm.selectGroup("slow", toggle = true))
        vm.clearSelection()
        pending.join()
        assertTrue(vm.selectedAlbums.isEmpty())
        assertTrue(vm.selected.isEmpty())
        assertFalse(vm.busy)
    }

    @Test
    fun selectingAllInOpenAlbumStaysLocalAndCanBeClearedWithoutLeaving() = runTest {
        val cover = first.copy(album = "one")
        val vm =
            browser(
                object : DeviceMediaRepository {
                    override suspend fun browse(
                        album: String?,
                        albumsOnly: Boolean,
                        scan: Boolean,
                        page: suspend (List<MediaItem>, Boolean, Int) -> Unit,
                    ) {
                        assertEquals("one", album)
                        page(listOf(cover, second.copy(album = "one")), true, 0)
                    }
                }
            )
        vm.folder = cover
        assertNull(vm.selectGroup(null))
        assertNull(vm.selectGroup("two", toggle = true))
        vm.selectGroup("one")!!.join()
        assertEquals(setOf("a", "b"), vm.selected.keys)
        assertTrue(vm.selectedAlbums.isEmpty())
        vm.clearSelection()
        assertTrue(vm.selected.isEmpty())
        assertEquals(cover, vm.folder)
    }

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
        val vm = browser(media)
        vm.load(BrowserMode.Gallery)
        vm.nextPage()
        nextRequested.await()
        val snapshot = vm.items
        val firstDay = vm.galleryDays.first().items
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
        assertEquals(listOf(first), firstDay)
        assertEquals(both, vm.galleryDays.flatMap { it.items })
        assertEquals(listOf(first, second), both)
        vm.toggle(second)
        vm.load(BrowserMode.Trash)
        testScheduler.runCurrent()
        assertEquals(listOf(second), vm.items)
        assertTrue(vm.galleryDays.isEmpty())
        vm.toggle(first)
        assertEquals(setOf(second.uri), vm.selected.keys)
        assertEquals(listOf(first), snapshot)
        assertEquals(listOf(first, second), both)
    }
}

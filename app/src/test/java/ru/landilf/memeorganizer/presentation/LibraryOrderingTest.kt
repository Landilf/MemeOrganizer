package ru.landilf.memeorganizer.presentation

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.model.meme.MemeMediaType
import ru.landilf.memeorganizer.domain.model.settings.LibrarySort
import ru.landilf.memeorganizer.domain.model.settings.SortDirection

class LibraryOrderingTest {
    private fun item(id: Long, added: Long, used: Long? = null, count: Long = 0) =
        Meme(
            id,
            "cat.png",
            MemeMediaType.Image,
            "image/png",
            Instant.ofEpochMilli(added),
            "hash-$id",
            "file-$id",
            lastUsedAt = used?.let(Instant::ofEpochMilli),
            usageCount = count,
        )

    private val library =
        listOf(item(1, 10, 70, 2), item(2, 20, 60, 2), item(3, 20), item(4, 5, 50, 5))

    @Test
    fun albumSummariesRespectCutoffAndKeepTheFirstCoverOnTies() {
        assertEquals(
            AlbumSummary(2, library[1]),
            albumSummary(SystemAlbum.RecentlyAdded, library, 20),
        )
        assertEquals(
            AlbumSummary(2, library[0]),
            albumSummary(SystemAlbum.RecentlyUsed, library, 60),
        )
        assertEquals(AlbumSummary(0, null), albumSummary(SystemAlbum.RecentlyUsed, library, 71))
    }

    private fun List<Meme>.ids() = map { it.id }

    @Test
    fun hiddenFavoritesStayInFavoritesAndRecentAlbums() {
        val hidden = item(2, 20, 30).copy(hiddenFromHome = true, isFavorite = true)
        val source = listOf(item(1, 10), hidden)
        val ordered = OrderedLibrary(source, LibrarySort.AddedAt, SortDirection.Descending)
        assertEquals(listOf(1L), ordered.home.ids())
        assertEquals(listOf(2L), ordered.favorites.ids())
        assertEquals(listOf(2L), source.recentlyAdded(20).ids())
        assertEquals(listOf(2L), source.recentlyUsed(30).ids())
    }

    @Test
    fun addedAtBreaksTimestampTiesById() {
        val sorted = library.sortedByPreference(LibrarySort.AddedAt, SortDirection.Descending)
        assertEquals(listOf(3L, 2L, 1L, 4L), sorted.ids())
        assertEquals(listOf(1L, 2L, 3L, 4L), library.ids())
    }

    @Test
    fun ascendingOrderReversesTimestampAndId() {
        val sorted = library.sortedByPreference(LibrarySort.AddedAt, SortDirection.Ascending)
        assertEquals(listOf(4L, 1L, 2L, 3L), sorted.ids())
    }

    @Test
    fun usageCountWinsOverRecencyAndNeverUsedComesLast() {
        val sorted = library.sortedByPreference(LibrarySort.UsageCount, SortDirection.Descending)
        assertEquals(listOf(4L, 1L, 2L, 3L), sorted.ids())
    }

    @Test
    fun equalUsageAndLastUseFallBackToCreationTime() {
        val neverUsed = listOf(item(1, 10), item(2, 20))
        val sorted = neverUsed.sortedByPreference(LibrarySort.UsageCount, SortDirection.Descending)
        assertEquals(listOf(2L, 1L), sorted.ids())
    }

    @Test
    fun groupsImagesGifsAndVideosWithNewestFirstInEachGroup() {
        val mixed =
            listOf(
                item(1, 60).copy(mediaType = MemeMediaType.Video),
                item(2, 20),
                item(3, 50).copy(mediaType = MemeMediaType.Gif),
                item(4, 40),
            )
        val sorted = mixed.sortedByPreference(LibrarySort.MediaType, SortDirection.Descending)
        assertEquals(listOf(4L, 2L, 3L, 1L), sorted.ids())
    }

    @Test
    fun favoritesFollowReversedMediaOrderWithoutChangingTheSource() {
        val mixed =
            listOf(
                item(1, 60).copy(mediaType = MemeMediaType.Video, isFavorite = true),
                item(2, 20).copy(isFavorite = true),
                item(3, 50).copy(mediaType = MemeMediaType.Gif),
                item(4, 40).copy(isFavorite = true),
            )
        val ordered = OrderedLibrary(mixed, LibrarySort.MediaType, SortDirection.Ascending)
        assertEquals(listOf(1L, 3L, 2L, 4L), ordered.home.ids())
        assertEquals(listOf(1L, 2L, 4L), ordered.favorites.ids())
        assertEquals(listOf(1L, 2L, 3L, 4L), mixed.ids())
    }

    @Test
    fun recentlyAddedIncludesBoundaryAndIgnoresLastUse() {
        assertEquals(listOf(2L, 3L), library.recentlyAdded(20).ids())
    }

    @Test
    fun recentlyUsedOrdersByLastUseAndExcludesUnusedAndExpiredItems() {
        assertEquals(listOf(1L, 2L), library.reversed().recentlyUsed(60).ids())
    }
}

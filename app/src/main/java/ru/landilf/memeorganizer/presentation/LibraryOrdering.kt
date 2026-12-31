package ru.landilf.memeorganizer.presentation

import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.model.meme.MemeMediaType
import ru.landilf.memeorganizer.domain.model.settings.LibrarySort
import ru.landilf.memeorganizer.domain.model.settings.SortDirection

internal class OrderedLibrary(
    memes: List<Meme>,
    val sort: LibrarySort,
    val direction: SortDirection,
) {
    private val all = memes.sortedByPreference(sort, direction)
    val home = if (all.any { it.hiddenFromHome }) all.filterNot { it.hiddenFromHome } else all
    val favorites = all.filter { it.isFavorite }
}

internal fun List<Meme>.sortedByPreference(
    sort: LibrarySort,
    direction: SortDirection,
): List<Meme> {
    val defaultOrder =
        when (sort) {
            LibrarySort.AddedAt ->
                sortedWith(compareByDescending<Meme> { it.addedAt }.thenByDescending { it.id })
            LibrarySort.UsageCount ->
                sortedWith(
                    compareByDescending<Meme> { it.usageCount }
                        .thenByDescending { it.lastUsedAt }
                        .thenByDescending { it.addedAt }
                )
            LibrarySort.MediaType ->
                sortedWith(
                    compareBy<Meme> { it.mediaType.sortOrder }.thenByDescending { it.addedAt }
                )
        }
    return if (direction == SortDirection.Ascending) defaultOrder.reversed() else defaultOrder
}

private val MemeMediaType.sortOrder: Int
    get() =
        when (this) {
            MemeMediaType.Image -> 0
            MemeMediaType.Gif -> 1
            MemeMediaType.Video -> 2
        }

internal fun List<Meme>.recentlyAdded(startMillis: Long) = filter {
    it.addedAt.toEpochMilli() >= startMillis
}

internal fun List<Meme>.recentlyUsed(startMillis: Long) =
    filter { meme -> meme.lastUsedAt?.toEpochMilli()?.let { it >= startMillis } == true }
        .sortedByDescending { it.lastUsedAt }

package ru.landilf.memeorganizer.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.model.settings.LibrarySort
import ru.landilf.memeorganizer.domain.model.settings.SortDirection

private const val RECENT_ALBUM_PERIOD_MILLIS = 30L * 24 * 60 * 60 * 1_000

@Composable
internal fun rememberOrderedLibrary(
    memes: List<Meme>?,
    sort: LibrarySort,
    direction: SortDirection,
): OrderedLibrary? =
    produceState<OrderedLibrary?>(null, memes, sort, direction) {
            value =
                memes?.let {
                    withContext(Dispatchers.Default) { OrderedLibrary(it, sort, direction) }
                }
        }
        .value

@Composable
internal fun rememberRecentAlbumStart(): Long {
    val now by
        produceState(System.currentTimeMillis()) {
            while (true) {
                delay(1.minutes)
                value = System.currentTimeMillis()
            }
        }
    return now - RECENT_ALBUM_PERIOD_MILLIS
}

@Composable
internal fun rememberSystemAlbum(memes: List<Meme>, album: SystemAlbum?, start: Long): List<Meme>? {
    if (album == null) return null
    return key(album) {
        produceState<List<Meme>?>(null, memes, start) {
                value =
                    withContext(Dispatchers.Default) {
                        when (album) {
                            SystemAlbum.RecentlyAdded -> memes.recentlyAdded(start)
                            SystemAlbum.RecentlyUsed -> memes.recentlyUsed(start)
                        }
                    }
            }
            .value
    }
}

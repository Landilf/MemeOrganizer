package ru.landilf.memeorganizer.presentation

import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.album.Album
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.presentation.library.LibraryViewModel

internal data class AlbumSelectionState(
    val title: String?,
    val editable: Album?,
    val customIds: Set<Long>,
    val targets: Set<Long>?,
    val hasItems: Boolean,
)

@Composable
internal fun rememberAlbumSelectionState(
    selectedAlbums: Set<AlbumSelection>,
    memes: List<Meme>,
    albums: List<Album>,
    libraryViewModel: LibraryViewModel,
    recentStartMillis: Long,
): AlbumSelectionState {
    val albumSelected = selectedAlbums.isNotEmpty()
    val customIds =
        remember(selectedAlbums) {
            selectedAlbums.filterIsInstance<AlbumSelection.Custom>().mapTo(linkedSetOf()) { it.id }
        }
    val singleAlbum = selectedAlbums.singleOrNull()
    val albumWithOptions =
        (singleAlbum as? AlbumSelection.Custom)?.let { target ->
            albums.firstOrNull { it.id == target.id }
        }
    val albumTitle =
        when (singleAlbum) {
            is SystemAlbum -> stringResource(singleAlbum.title)
            is AlbumSelection.Custom -> albumWithOptions?.name
            null ->
                if (albumSelected)
                    stringResource(R.string.import_selected_count, selectedAlbums.size)
                else null
        }
    val albumTargets: Set<Long>? =
        if (albumSelected) {
            key(selectedAlbums) {
                val membership =
                    remember(memes, selectedAlbums, recentStartMillis, libraryViewModel) {
                        val start = recentStartMillis
                        libraryViewModel
                            .observeMemeIdsByAlbum(customIds)
                            .map { idsByAlbum ->
                                selectedAlbums.flatMapTo(linkedSetOf<Long>()) { album ->
                                    when (album) {
                                        is AlbumSelection.Custom -> idsByAlbum[album.id].orEmpty()
                                        SystemAlbum.RecentlyAdded ->
                                            memes.recentlyAdded(start).map(Meme::id)
                                        SystemAlbum.RecentlyUsed ->
                                            memes.recentlyUsed(start).map(Meme::id)
                                    }
                                }
                            }
                            .flowOn(Dispatchers.Default)
                    }
                membership.collectAsStateWithLifecycle(initialValue = null).value
            }
        } else null
    // A fresh Room subscription has no value yet, which is different from an empty album.
    val hasItems =
        when {
            !albumSelected -> false
            albumTargets != null -> albumTargets.isNotEmpty()
            else ->
                remember(selectedAlbums, albums, memes, recentStartMillis) {
                    albums.any { it.id in customIds && it.coverMemeId != null } ||
                        (SystemAlbum.RecentlyAdded in selectedAlbums &&
                            memes.any { it.addedAt.toEpochMilli() >= recentStartMillis }) ||
                        (SystemAlbum.RecentlyUsed in selectedAlbums &&
                            memes.any {
                                (it.lastUsedAt?.toEpochMilli() ?: 0L) >= recentStartMillis
                            })
                }
        }
    return AlbumSelectionState(albumTitle, albumWithOptions, customIds, albumTargets, hasItems)
}

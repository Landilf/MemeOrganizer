package ru.landilf.memeorganizer.presentation

import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.album.Album
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.model.settings.AppSettings
import ru.landilf.memeorganizer.presentation.common.EmptyState
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

internal sealed interface AlbumSelection : java.io.Serializable {
    data class Custom(val id: Long) : AlbumSelection
}

internal enum class SystemAlbum(@param:StringRes val title: Int) : AlbumSelection {
    RecentlyAdded(R.string.albums_recently_added),
    RecentlyUsed(R.string.albums_recently_used),
}

internal const val ALBUM_GRID_COLUMNS = 2

@Composable
internal fun AlbumGrid(
    albumsGridState: LazyGridState,
    modifier: Modifier = Modifier,
    content: LazyGridScope.() -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(ALBUM_GRID_COLUMNS),
        state = albumsGridState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(AppSpacing.subsection),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.subsection),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.subsection),
        content = content,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LibraryAlbumsGrid(
    albums: List<Album>,
    memes: List<Meme>,
    albumsGridState: LazyGridState,
    appSettings: AppSettings,
    recentStartMillis: Long,
    selectedAlbums: Set<AlbumSelection>,
    onToggle: (AlbumSelection) -> Unit,
    onOpen: (Long) -> Unit,
    onOpenSystem: (SystemAlbum) -> Unit,
) {
    val visibleSystemAlbums =
        SystemAlbum.entries.filter { album ->
            when (album) {
                SystemAlbum.RecentlyAdded -> appSettings.showRecentlyAddedAlbum
                SystemAlbum.RecentlyUsed -> appSettings.showRecentlyUsedAlbum
            }
        }
    if (visibleSystemAlbums.isEmpty() && albums.isEmpty()) {
        EmptyState(
            message = stringResource(R.string.albums_empty),
            style = MaterialTheme.typography.titleLarge,
        )
        return
    }
    val memesById = remember(memes) { memes.associateBy(Meme::id) }
    AlbumGrid(albumsGridState) {
        items(visibleSystemAlbums, key = { "system_${it.name}" }) { album ->
            val (count, cover) =
                remember(album, memes, recentStartMillis) {
                    val contents =
                        when (album) {
                            SystemAlbum.RecentlyAdded -> memes.recentlyAdded(recentStartMillis)
                            SystemAlbum.RecentlyUsed ->
                                memes.filter {
                                    (it.lastUsedAt?.toEpochMilli() ?: Long.MIN_VALUE) >=
                                        recentStartMillis
                                }
                        }
                    val cover =
                        when (album) {
                            SystemAlbum.RecentlyAdded -> contents.maxByOrNull { it.addedAt }
                            SystemAlbum.RecentlyUsed ->
                                contents.maxByOrNull { it.lastUsedAt ?: java.time.Instant.MIN }
                        }
                    contents.size to cover
                }
            AlbumGridItem(
                name = stringResource(album.title),
                itemCount = count,
                cover = cover,
                onOpen = { onOpenSystem(album) },
                onToggle = { onToggle(album) },
                selecting = selectedAlbums.isNotEmpty(),
                selected = album in selectedAlbums,
            )
        }
        items(albums, key = { "album_${it.id}" }) { album ->
            val target = AlbumSelection.Custom(album.id)
            AlbumGridItem(
                name = album.name,
                hideFromHome = album.hideFromHome,
                itemCount = album.itemCount,
                cover = album.coverMemeId?.let(memesById::get),
                onOpen = { onOpen(album.id) },
                onToggle = { onToggle(target) },
                selecting = selectedAlbums.isNotEmpty(),
                selected = target in selectedAlbums,
            )
        }
    }
}

package ru.landilf.memeorganizer.presentation

import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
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

internal enum class SystemAlbum(@param:StringRes val title: Int) {
    RecentlyAdded(R.string.albums_recently_added),
    RecentlyUsed(R.string.albums_recently_used),
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LibraryAlbumsGrid(
    albums: List<Album>,
    memes: List<Meme>,
    albumsGridState: LazyGridState,
    appSettings: AppSettings,
    recentStartMillis: Long,
    selectedAlbumId: Long?,
    onSelect: (Long?) -> Unit,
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
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        state = albumsGridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(AppSpacing.subsection),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.subsection),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.subsection),
    ) {
        items(visibleSystemAlbums, key = { "system_${it.name}" }) { album ->
            val cover =
                when (album) {
                    SystemAlbum.RecentlyAdded ->
                        memes
                            .filter { it.addedAt.toEpochMilli() >= recentStartMillis }
                            .maxByOrNull { it.addedAt }
                    SystemAlbum.RecentlyUsed ->
                        memes
                            .filter { (it.lastUsedAt?.toEpochMilli() ?: 0L) >= recentStartMillis }
                            .maxByOrNull { it.lastUsedAt ?: java.time.Instant.MIN }
                }
            AlbumGridItem(
                name = stringResource(album.title),
                cover = cover,
                onClick = { if (selectedAlbumId != null) onSelect(null) else onOpenSystem(album) },
            )
        }
        items(albums, key = { "album_${it.id}" }) { album ->
            AlbumGridItem(
                name = album.name,
                cover = album.coverMemeId?.let(memesById::get),
                onClick = {
                    if (selectedAlbumId != null)
                        onSelect(if (selectedAlbumId == album.id) null else album.id)
                    else onOpen(album.id)
                },
                onLongClick = { onSelect(album.id) },
                selected = selectedAlbumId == album.id,
            )
        }
    }
}

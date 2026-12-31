package ru.landilf.memeorganizer.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingStatus
import ru.landilf.memeorganizer.domain.model.settings.AppSettings
import ru.landilf.memeorganizer.presentation.common.AppCircularProgressIndicator as CircularProgressIndicator
import ru.landilf.memeorganizer.presentation.common.EmptyState
import ru.landilf.memeorganizer.presentation.common.MediaGrid

internal class LibraryGridStates(
    val home: LazyGridState,
    val favorites: LazyGridState,
    val albums: LazyGridState,
)

@Composable
internal fun rememberLibraryGridStates(
    library: OrderedLibrary?,
    settings: AppSettings,
): LibraryGridStates {
    // Reset both grids with the new order so neither anchors to a previously visible file.
    val appliedSort = library?.sort ?: settings.librarySort
    val appliedDirection = library?.direction ?: settings.librarySortDirection
    val homeGridState =
        rememberSaveable(appliedSort, appliedDirection, saver = LazyGridState.Saver) {
            LazyGridState()
        }
    val favoritesGridState =
        rememberSaveable(appliedSort, appliedDirection, saver = LazyGridState.Saver) {
            LazyGridState()
        }
    val albumsGridState = rememberLazyGridState()

    return remember(homeGridState, favoritesGridState, albumsGridState) {
        LibraryGridStates(homeGridState, favoritesGridState, albumsGridState)
    }
}

internal fun OrderedLibrary?.memesFor(tab: MainTab): List<Meme> =
    when (tab) {
        MainTab.Home -> this?.home.orEmpty()
        MainTab.Favorites -> this?.favorites.orEmpty()
        MainTab.Albums -> emptyList()
    }

@Composable
internal fun LibraryPager(
    pagerState: PagerState,
    grids: LibraryGridStates,
    library: OrderedLibrary?,
    hasMedia: Boolean,
    albumsLoading: Boolean,
    albumSelected: Boolean,
    selection: MemeSelection,
    indexingStatuses: Map<Long, MediaIndexingStatus>,
    onIndexingFailure: (Long) -> Unit,
    onOpen: (Long, MainTab) -> Unit,
    albums: @Composable () -> Unit,
) {
    HorizontalPager(
        state = pagerState,
        userScrollEnabled = selection.ids.isEmpty() && !albumSelected,
        modifier = Modifier.fillMaxSize(),
    ) { page ->
        val tab = MainTab.entries[page]
        val loading = if (tab == MainTab.Albums) albumsLoading else library == null
        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (tab == MainTab.Albums) albums()
        else
            LibraryMemePage(
                tab,
                library.memesFor(tab),
                hasMedia,
                if (tab == MainTab.Home) grids.home else grids.favorites,
                selection,
                indexingStatuses,
                onIndexingFailure,
            ) {
                onOpen(it.id, tab)
            }
    }
}

@Composable
private fun LibraryMemePage(
    tab: MainTab,
    memes: List<Meme>,
    hasMedia: Boolean,
    gridState: LazyGridState,
    selection: MemeSelection,
    indexingStatuses: Map<Long, MediaIndexingStatus>,
    onIndexingFailure: (Long) -> Unit,
    onOpen: (Meme) -> Unit,
) {
    if (memes.isEmpty()) {
        EmptyState(
            message =
                stringResource(
                    if (tab == MainTab.Home && hasMedia) R.string.library_all_hidden
                    else tab.message
                ),
            style = MaterialTheme.typography.titleLarge,
            supportingText =
                when (tab) {
                    MainTab.Home ->
                        stringResource(
                            if (hasMedia) R.string.library_all_hidden_hint
                            else R.string.library_add_hint
                        )
                    MainTab.Favorites -> stringResource(R.string.favorites_add_hint)
                    MainTab.Albums -> null
                },
        )
        return
    }
    MediaGrid(modifier = Modifier.fillMaxSize(), state = gridState) {
        items(
            items = memes,
            key = { it.id },
            contentType = { if (it.mimeType.startsWith("video/")) "video" else "image" },
        ) { meme ->
            LibraryMemeTile(meme, selection, indexingStatuses[meme.id], onIndexingFailure) {
                onOpen(meme)
            }
        }
    }
}

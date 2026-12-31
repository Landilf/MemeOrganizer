package ru.landilf.memeorganizer.presentation.media

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.CancellationException
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.importing.MediaItem
import ru.landilf.memeorganizer.presentation.common.*

// Keep scroll positions and covers when a folder temporarily replaces the tabs.
internal class GalleryState(
    val pager: PagerState,
    val recentGrid: LazyGridState,
    val albumsGrid: LazyGridState,
) {
    var retryVersion by mutableIntStateOf(0)
        private set

    var albums by mutableStateOf<Result<List<MediaItem>>?>(null)
        private set

    fun retryCovers() {
        albums = null
        retryVersion++
    }

    suspend fun loadCovers(load: suspend () -> List<MediaItem>) {
        if (albums != null) return
        albums =
            try {
                Result.success(load())
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Result.failure(error)
            }
    }
}

@Composable
internal fun rememberGalleryState(revision: Int): GalleryState {
    val pager = rememberPagerState(pageCount = { 2 })
    val recent = rememberLazyGridState()
    val albums = rememberLazyGridState()
    return remember(revision, pager, recent, albums) { GalleryState(pager, recent, albums) }
}

@Composable
internal fun GalleryPages(
    vm: MediaBrowserViewModel,
    gallery: GalleryState,
    selecting: Boolean,
    systemPicker: () -> Unit,
    pickerOpen: Boolean,
    onPreview: (MediaItem) -> Unit,
) {
    val pager = gallery.pager
    HorizontalPager(
        state = pager,
        userScrollEnabled = !selecting,
        // Keep both grids composed during a swipe.
        beyondViewportPageCount = 1,
        modifier = Modifier.fillMaxSize(),
        verticalAlignment = Alignment.Top,
    ) { page ->
        val covers = page == 1
        if (covers)
            LaunchedEffect(gallery, gallery.retryVersion) {
                gallery.loadCovers { vm.readAlbumCovers() }
            }
        val albums = gallery.albums
        val failed = if (covers) albums?.isFailure == true else vm.error
        val rows = if (covers) albums?.getOrNull() else vm.items.takeUnless { vm.loading }
        when {
            failed ->
                BrowserUnavailable(
                    access = true,
                    onRetry = {
                        if (covers) gallery.retryCovers() else vm.load(BrowserMode.Gallery)
                    },
                    onSystemPicker = systemPicker,
                    pickerOpen = pickerOpen,
                )
            rows == null -> AppLinearProgressIndicator(Modifier.fillMaxWidth())
            rows.isEmpty() ->
                EmptyState(stringResource(R.string.media_empty), MaterialTheme.typography.bodyLarge)
            covers ->
                PickerAlbums(vm, rows, gallery.albumsGrid, prefetch = page != pager.settledPage)
            else ->
                BrowserGrid(
                    vm,
                    rows,
                    BrowserMode.Gallery,
                    gallery.recentGrid,
                    prefetch = page != pager.settledPage,
                ) {
                    onPreview(it)
                }
        }
    }
}

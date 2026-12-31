package ru.landilf.memeorganizer.presentation

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingProgress
import ru.landilf.memeorganizer.domain.model.settings.AppSettings
import ru.landilf.memeorganizer.domain.model.settings.LibrarySort
import ru.landilf.memeorganizer.domain.model.settings.SortDirection
import ru.landilf.memeorganizer.presentation.common.AnimatedDropdownMenu
import ru.landilf.memeorganizer.presentation.common.AppCircularProgressIndicator as CircularProgressIndicator
import ru.landilf.memeorganizer.presentation.common.CancelSelectionButton
import ru.landilf.memeorganizer.presentation.common.FloatingMenuItemSurface
import ru.landilf.memeorganizer.presentation.common.LocalAlternativeDropdownMenus
import ru.landilf.memeorganizer.presentation.common.StaggeredMenuItem
import ru.landilf.memeorganizer.presentation.theme.appTopBarColors

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun LibraryTopBar(
    albumName: String?,
    selectionCount: Int,
    albumsTab: Boolean,
    hasItems: Boolean,
    processingEnabled: Boolean,
    indexingProgress: MediaIndexingProgress?,
    appSettings: AppSettings,
    sortMenuExpanded: Boolean,
    onOverlayAnchor: ((Rect) -> Unit)?,
    onSortMenuChange: (Boolean) -> Unit,
    onLibrarySortSelected: (LibrarySort) -> Unit,
    onLibrarySortDirectionSelected: (SortDirection) -> Unit,
    onCancelSelection: () -> Unit,
    onProcessSelection: () -> Unit,
    onProcessAll: () -> Unit,
    onIndexingHistoryClick: () -> Unit,
    onSearchClick: () -> Unit,
    onSettingsClick: () -> Unit,
) {
    CenterAlignedTopAppBar(
        colors = appTopBarColors(),
        title = {
            if (albumName != null) {
                Text(albumName, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else if (selectionCount > 0) {
                Text(stringResource(R.string.import_selected_count, selectionCount))
            }
        },
        navigationIcon = {
            if (selectionCount > 0 || albumName != null) {
                CancelSelectionButton { onCancelSelection() }
            }
        },
        actions = {
            if (albumName != null || selectionCount > 0) {
                IconButton(
                    onClick = if (albumName != null) onProcessAll else onProcessSelection,
                    enabled = processingEnabled && (albumName == null || hasItems),
                ) {
                    Icon(Icons.Default.Refresh, stringResource(R.string.library_reprocess))
                }
            } else {
                if (!albumsTab) {
                    Box(Modifier.menuAnchorBounds(onOverlayAnchor)) {
                        IconButton(onClick = { onSortMenuChange(!sortMenuExpanded) }) {
                            Icon(
                                Icons.Default.FilterList,
                                contentDescription = stringResource(R.string.library_sort),
                            )
                        }
                        if (!appSettings.expandableSortMenu && onOverlayAnchor == null)
                            AnimatedDropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { onSortMenuChange(false) },
                            ) {
                                LibrarySortMenuItems(
                                    appSettings,
                                    onLibrarySortSelected,
                                    onLibrarySortDirectionSelected,
                                )
                            }
                    }
                }
                IconButton(onClick = onIndexingHistoryClick) {
                    Icon(
                        Icons.Default.History,
                        contentDescription = stringResource(R.string.indexing_history_open),
                    )
                }
                val showProgress = indexingProgress != null
                if (!albumsTab || showProgress) {
                    IconButton(
                        onClick = if (showProgress) onIndexingHistoryClick else onProcessAll,
                        enabled = showProgress || (hasItems && processingEnabled),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription =
                                    stringResource(
                                        if (showProgress) R.string.indexing_history_open
                                        else R.string.library_reprocess
                                    ),
                            )
                            indexingProgress?.let { progress ->
                                CircularProgressIndicator(
                                    progress = { progress.fraction },
                                    modifier = Modifier.size(32.dp),
                                    strokeWidth = 2.dp,
                                )
                            }
                        }
                    }
                }
                IconButton(onClick = onSearchClick) {
                    Icon(
                        Icons.Default.Search,
                        contentDescription = stringResource(R.string.search_open),
                    )
                }
                IconButton(onClick = onSettingsClick) {
                    Icon(
                        Icons.Default.Settings,
                        contentDescription = stringResource(R.string.settings_open),
                    )
                }
            }
        },
    )
}

@Composable
internal fun LibrarySortMenuItems(
    appSettings: AppSettings,
    onLibrarySortSelected: (LibrarySort) -> Unit,
    onLibrarySortDirectionSelected: (SortDirection) -> Unit,
) {
    LibrarySort.entries.forEachIndexed { index, sort ->
        StaggeredMenuItem(order = index, itemCount = LibrarySort.entries.size) {
            FloatingMenuItemSurface {
                SortMenuOption(
                    sort = sort,
                    selected = appSettings.librarySort,
                    direction = appSettings.librarySortDirection,
                    iconOnRight = LocalAlternativeDropdownMenus.current,
                    onSortSelected = onLibrarySortSelected,
                    onDirectionSelected = onLibrarySortDirectionSelected,
                )
            }
        }
    }
}

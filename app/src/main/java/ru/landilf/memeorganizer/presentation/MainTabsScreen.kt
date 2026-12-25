package ru.landilf.memeorganizer.presentation

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.album.Album
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingProgress
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingStatus
import ru.landilf.memeorganizer.domain.model.settings.AppSettings
import ru.landilf.memeorganizer.domain.model.settings.LibrarySort
import ru.landilf.memeorganizer.domain.model.settings.SortDirection
import ru.landilf.memeorganizer.presentation.album.AlbumContentsScreen
import ru.landilf.memeorganizer.presentation.common.AnimatedDropdownMenu
import ru.landilf.memeorganizer.presentation.common.AnimatedExpander
import ru.landilf.memeorganizer.presentation.common.AppCircularProgressIndicator as CircularProgressIndicator
import ru.landilf.memeorganizer.presentation.common.CancelSelectionButton
import ru.landilf.memeorganizer.presentation.common.ConfirmationDialog
import ru.landilf.memeorganizer.presentation.common.DROPDOWN_MENU_ANIMATION_DURATION_MILLIS
import ru.landilf.memeorganizer.presentation.common.EmptyState
import ru.landilf.memeorganizer.presentation.common.FloatingMenuItemSurface
import ru.landilf.memeorganizer.presentation.common.LocalAlternativeDropdownMenus
import ru.landilf.memeorganizer.presentation.common.MediaIndexingBadge
import ru.landilf.memeorganizer.presentation.common.MediaThumbnail
import ru.landilf.memeorganizer.presentation.common.SelectionAction
import ru.landilf.memeorganizer.presentation.common.StaggeredMenuItem
import ru.landilf.memeorganizer.presentation.importing.ImportSourceMenu
import ru.landilf.memeorganizer.presentation.importing.ImportSummary
import ru.landilf.memeorganizer.presentation.importing.ImportSummaryDialog
import ru.landilf.memeorganizer.presentation.indexing.ManualIndexingRequest
import ru.landilf.memeorganizer.presentation.indexing.createManualIndexingRequest
import ru.landilf.memeorganizer.presentation.library.AlbumNameDialog
import ru.landilf.memeorganizer.presentation.library.AlbumNameError
import ru.landilf.memeorganizer.presentation.library.AlbumPickerDialog
import ru.landilf.memeorganizer.presentation.library.DeleteMemesConfirmationDialog
import ru.landilf.memeorganizer.presentation.library.LibraryViewModel
import ru.landilf.memeorganizer.presentation.library.LibraryViewer
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

private enum class MainTab(val title: Int, val icon: ImageVector, val message: Int) {
    Albums(R.string.navigation_albums, Icons.Default.Collections, R.string.albums_empty),
    Home(R.string.navigation_home, Icons.Default.Home, R.string.library_empty),
    Favorites(R.string.navigation_favorites, Icons.Default.Favorite, R.string.favorites_empty),
}

private enum class SystemAlbum(@StringRes val title: Int) {
    RecentlyAdded(R.string.albums_recently_added),
    RecentlyUsed(R.string.albums_recently_used),
}

private const val RECENT_ALBUM_PERIOD_MILLIS = 30L * 24 * 60 * 60 * 1_000

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun MainTabsScreen(
    onSettingsClick: () -> Unit,
    onSearchClick: () -> Unit,
    onIndexingHistoryClick: () -> Unit,
    onOpenModelSettings: () -> Unit,
    onFilesSelected: (List<String>) -> Unit,
    memes: List<Meme>,
    albums: List<Album>,
    memesLoading: Boolean,
    albumsLoading: Boolean,
    indexingStatuses: Map<Long, MediaIndexingStatus>,
    manualIndexingInProgress: Boolean,
    indexingProgress: MediaIndexingProgress?,
    appSettings: AppSettings,
    libraryViewModel: LibraryViewModel,
    onLibrarySortSelected: (LibrarySort) -> Unit,
    onLibrarySortDirectionSelected: (SortDirection) -> Unit,
    summary: ImportSummary?,
    onSummaryShown: () -> Unit,
) {
    val tabs = MainTab.entries
    val pagerState =
        rememberPagerState(initialPage = MainTab.Home.ordinal, pageCount = { tabs.size })
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var menuExpanded by rememberSaveable { mutableStateOf(false) }
    var sortMenuExpanded by rememberSaveable { mutableStateOf(false) }
    var openedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var openedFromFavorites by rememberSaveable { mutableStateOf(false) }
    var openedFromAlbum by rememberSaveable { mutableStateOf(false) }
    var openedAlbumId by rememberSaveable { mutableStateOf<Long?>(null) }
    var openedSystemAlbum by rememberSaveable { mutableStateOf<SystemAlbum?>(null) }
    val homeGridState = rememberLazyGridState()
    val favoritesGridState = rememberLazyGridState()
    val albumsGridState = rememberLazyGridState()
    var previousSort by remember {
        mutableStateOf(appSettings.librarySort to appSettings.librarySortDirection)
    }
    LaunchedEffect(appSettings.librarySort, appSettings.librarySortDirection) {
        val currentSort = appSettings.librarySort to appSettings.librarySortDirection
        if (currentSort != previousSort) {
            homeGridState.requestScrollToItem(0)
            favoritesGridState.requestScrollToItem(0)
            previousSort = currentSort
        }
    }
    val albumContentsGridState =
        rememberSaveable(openedAlbumId, openedSystemAlbum, saver = LazyGridState.Saver) {
            LazyGridState()
        }
    var albumDialogVisible by rememberSaveable { mutableStateOf(false) }
    var albumPickerVisible by rememberSaveable { mutableStateOf(false) }
    var albumName by rememberSaveable { mutableStateOf("") }
    var albumOptionsId by rememberSaveable { mutableStateOf<Long?>(null) }
    var albumRenameId by rememberSaveable { mutableStateOf<Long?>(null) }
    var albumDeleteId by rememberSaveable { mutableStateOf<Long?>(null) }
    var renamedAlbumName by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf<Long>()) }
    var selectionResetVersion by remember { mutableStateOf(0) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var manualIndexingRequest by remember { mutableStateOf<ManualIndexingRequest?>(null) }
    val deleteError by libraryViewModel.deleteError.collectAsStateWithLifecycle()
    val indexingFailure by libraryViewModel.indexingFailure.collectAsStateWithLifecycle()
    val albumCreationError by libraryViewModel.albumCreationError.collectAsStateWithLifecycle()

    LaunchedEffect(
        pagerState.currentPage,
        selected.isNotEmpty(),
        openedId,
        openedAlbumId,
        openedSystemAlbum,
    ) {
        if (
            tabs[pagerState.currentPage] == MainTab.Albums ||
                selected.isNotEmpty() ||
                openedId != null ||
                openedAlbumId != null ||
                openedSystemAlbum != null
        )
            sortMenuExpanded = false
        if (
            tabs[pagerState.currentPage] != MainTab.Home ||
                selected.isNotEmpty() ||
                openedId != null ||
                openedAlbumId != null ||
                openedSystemAlbum != null
        )
            menuExpanded = false
    }
    val albumRenameError by libraryViewModel.albumRenameError.collectAsStateWithLifecycle()
    val albumMemesState by libraryViewModel.albumMemes.collectAsStateWithLifecycle()
    val albumMemes =
        albumMemesState.memes.takeIf { albumMemesState.albumId == openedAlbumId }.orEmpty()
    val openedAlbum = albums.firstOrNull { it.id == openedAlbumId }
    val sortedMemes =
        remember(memes, appSettings.librarySort, appSettings.librarySortDirection) {
            memes.sortedByPreference(appSettings.librarySort, appSettings.librarySortDirection)
        }
    val visibleSystemAlbums =
        SystemAlbum.entries.filter { album ->
            when (album) {
                SystemAlbum.RecentlyAdded -> appSettings.showRecentlyAddedAlbum
                SystemAlbum.RecentlyUsed -> appSettings.showRecentlyUsedAlbum
            }
        }
    val recentStartMillis = System.currentTimeMillis() - RECENT_ALBUM_PERIOD_MILLIS
    val systemAlbumMemes =
        when (openedSystemAlbum) {
            SystemAlbum.RecentlyAdded -> memes.recentlyAdded(recentStartMillis)
            SystemAlbum.RecentlyUsed -> memes.recentlyUsed(recentStartMillis)
            null -> emptyList()
        }
    val albumWithOptions = albums.firstOrNull { it.id == albumOptionsId }
    LaunchedEffect(pagerState.currentPage) {
        if (tabs[pagerState.currentPage] != MainTab.Albums) albumOptionsId = null
    }
    val albumToRename = albums.firstOrNull { it.id == albumRenameId }
    val albumToDelete = albums.firstOrNull { it.id == albumDeleteId }
    fun requestIndexing(ids: Collection<Long>, selectedOnly: Boolean = false) {
        manualIndexingRequest = createManualIndexingRequest(ids, indexingStatuses, selectedOnly)
    }
    val processingEnabled = !manualIndexingInProgress && indexingProgress == null
    LaunchedEffect(openedAlbumId) {
        openedAlbumId?.let(libraryViewModel::openAlbum) ?: libraryViewModel.closeAlbum()
    }
    if (deleteError)
        AlertDialog(
            onDismissRequest = libraryViewModel::clearDeleteError,
            title = { Text(stringResource(R.string.library_delete_error)) },
            confirmButton = {
                TextButton(onClick = libraryViewModel::clearDeleteError) {
                    Text(stringResource(R.string.ok_button))
                }
            },
        )
    indexingFailure?.let { failure ->
        AlertDialog(
            onDismissRequest = libraryViewModel::dismissIndexingFailure,
            title = { Text(stringResource(R.string.indexing_failure_title)) },
            text = { Text(stringResource(R.string.indexing_failure_message, failure.reason)) },
            confirmButton = {
                TextButton(onClick = libraryViewModel::retryIndexingFailure) {
                    Text(stringResource(R.string.indexing_failure_retry))
                }
            },
            dismissButton = {
                TextButton(onClick = libraryViewModel::dismissIndexingFailure) {
                    Text(stringResource(R.string.cancel_button))
                }
            },
        )
    }
    manualIndexingRequest?.let { request ->
        AlertDialog(
            onDismissRequest = { manualIndexingRequest = null },
            title = {
                Text(
                    stringResource(
                        if (request.onlyIncomplete) {
                            R.string.library_process_incomplete_title
                        } else R.string.library_reprocess_all_title
                    )
                )
            },
            text = {
                Text(
                    stringResource(
                        if (request.onlyIncomplete) R.string.library_process_incomplete_message
                        else R.string.library_reprocess_all_message,
                        request.memeIds.size,
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        manualIndexingRequest = null
                        libraryViewModel.scheduleManualIndexing(
                            memeIds = request.memeIds,
                            onScheduled = { count ->
                                selected = emptySet()
                                selectionResetVersion++
                                Toast.makeText(
                                        context,
                                        context.getString(
                                            R.string.library_indexing_scheduled,
                                            count,
                                        ),
                                        Toast.LENGTH_SHORT,
                                    )
                                    .show()
                            },
                            onError = {
                                Toast.makeText(
                                        context,
                                        R.string.library_indexing_schedule_error,
                                        Toast.LENGTH_SHORT,
                                    )
                                    .show()
                            },
                        )
                    }
                ) {
                    Text(stringResource(R.string.library_reprocess_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { manualIndexingRequest = null }) {
                    Text(stringResource(R.string.cancel_button))
                }
            },
        )
    }
    if (openedId != null) {
        val viewerMemes =
            when {
                openedFromAlbum -> albumMemes
                openedSystemAlbum != null -> systemAlbumMemes
                openedFromFavorites -> sortedMemes.filter { it.isFavorite }
                else -> sortedMemes
            }
        LibraryViewer(
            memes = viewerMemes,
            initialId = openedId!!,
            viewModel = libraryViewModel,
            onBack = { openedId = null },
            albums = albums,
            currentAlbumId = if (openedFromAlbum) openedAlbumId else null,
        )
        return
    }
    if (albumDialogVisible) {
        val errorText =
            when (albumCreationError) {
                AlbumNameError.EmptyName -> R.string.albums_create_error_empty
                AlbumNameError.Duplicate -> R.string.albums_create_error_duplicate
                AlbumNameError.Failed -> R.string.albums_create_error_failed
                null -> null
            }
        AlbumNameDialog(
            title = R.string.albums_create_title,
            confirmLabel = R.string.albums_create,
            name = albumName,
            errorText = errorText,
            onNameChange = {
                albumName = it
                libraryViewModel.clearAlbumCreationError()
            },
            onConfirm = {
                libraryViewModel.createAlbum(albumName) {
                    albumName = ""
                    albumDialogVisible = false
                }
            },
            onDismiss = {
                libraryViewModel.clearAlbumCreationError()
                albumDialogVisible = false
            },
        )
    }
    if (albumToRename != null) {
        val errorText =
            when (albumRenameError) {
                AlbumNameError.EmptyName -> R.string.albums_rename_error_empty
                AlbumNameError.Duplicate -> R.string.albums_rename_error_duplicate
                AlbumNameError.Failed -> R.string.albums_rename_error_failed
                null -> null
            }
        AlbumNameDialog(
            title = R.string.albums_rename_title,
            confirmLabel = R.string.albums_rename,
            name = renamedAlbumName,
            errorText = errorText,
            onNameChange = {
                renamedAlbumName = it
                libraryViewModel.clearAlbumRenameError()
            },
            onConfirm = {
                libraryViewModel.renameAlbum(albumToRename.id, renamedAlbumName) {
                    albumRenameId = null
                }
            },
            onDismiss = {
                libraryViewModel.clearAlbumRenameError()
                albumRenameId = null
            },
        )
    }
    if (albumToDelete != null) {
        ConfirmationDialog(
            title = R.string.albums_delete_title,
            message = R.string.albums_delete_message,
            confirmLabel = R.string.dialog_delete,
            onConfirm = {
                libraryViewModel.deleteAlbum(albumToDelete.id) {
                    if (openedAlbumId == albumToDelete.id) openedAlbumId = null
                    albumDeleteId = null
                }
            },
            onDismiss = { albumDeleteId = null },
        )
    }
    if (openedAlbum != null) {
        AlbumContentsScreen(
            title = openedAlbum.name,
            gridState = albumContentsGridState,
            selectionResetVersion = selectionResetVersion,
            memes = albumMemes,
            loading = albumMemesState.albumId != openedAlbum.id || albumMemesState.memes == null,
            indexingStatuses = indexingStatuses,
            onBack = {
                openedAlbumId = null
                openedFromAlbum = false
            },
            onMemeClick = { meme ->
                openedFromAlbum = true
                openedFromFavorites = false
                openedId = meme.id
            },
            onIndexingFailure = libraryViewModel::openIndexingFailure,
            onManageAlbum = { albumOptionsId = openedAlbum.id },
            onRemoveMemes = { memeIds ->
                libraryViewModel.removeMemesFromAlbum(openedAlbum.id, memeIds)
            },
            onProcessAll = { requestIndexing(albumMemes.map(Meme::id)) },
            onProcessSelected = { requestIndexing(it, selectedOnly = true) },
            processingEnabled = processingEnabled,
        )
        return
    }
    if (openedSystemAlbum != null) {
        AlbumContentsScreen(
            title = stringResource(openedSystemAlbum!!.title),
            gridState = albumContentsGridState,
            selectionResetVersion = selectionResetVersion,
            memes = systemAlbumMemes,
            indexingStatuses = indexingStatuses,
            onBack = {
                openedSystemAlbum = null
                openedFromAlbum = false
            },
            onMemeClick = { meme ->
                openedFromAlbum = false
                openedFromFavorites = false
                openedId = meme.id
            },
            onIndexingFailure = libraryViewModel::openIndexingFailure,
            onProcessAll = { requestIndexing(systemAlbumMemes.map(Meme::id)) },
            onProcessSelected = { requestIndexing(it, selectedOnly = true) },
            processingEnabled = processingEnabled,
        )
        return
    }
    if (albumPickerVisible) {
        AlbumPickerDialog(
            albums = albums,
            onAlbumSelected = { album ->
                libraryViewModel.addMemesToAlbum(album.id, selected) {
                    selected = emptySet()
                    albumPickerVisible = false
                }
            },
            onDismiss = { albumPickerVisible = false },
        )
    }
    BackHandler(enabled = selected.isNotEmpty() || albumWithOptions != null) {
        selected = emptySet()
        albumOptionsId = null
    }
    BackHandler(enabled = sortMenuExpanded || menuExpanded) {
        sortMenuExpanded = false
        menuExpanded = false
    }
    if (confirmDelete) {
        DeleteMemesConfirmationDialog(
            onConfirm = {
                libraryViewModel.delete(selected)
                selected = emptySet()
                confirmDelete = false
            },
            onDismiss = { confirmDelete = false },
        )
    }
    fun acceptUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        uris.forEach { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
        }
        onFilesSelected(uris.map(Uri::toString))
    }

    val galleryPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) {
            acceptUris(it)
        }
    val filePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
            acceptUris(it)
        }
    val currentMemes =
        when (tabs[pagerState.currentPage]) {
            MainTab.Home -> sortedMemes
            MainTab.Favorites -> sortedMemes.filter { it.isFavorite }
            MainTab.Albums -> emptyList()
        }
    summary?.let { ImportSummaryDialog(it, onSummaryShown) }

    val modelAvailable by libraryViewModel.modelAvailable.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                colors =
                    TopAppBarDefaults.topAppBarColors(
                        navigationIconContentColor = MaterialTheme.colorScheme.primary,
                        actionIconContentColor = MaterialTheme.colorScheme.primary,
                    ),
                title = {
                    if (albumWithOptions != null) {
                        Text(albumWithOptions.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    } else if (selected.isNotEmpty()) {
                        Text(stringResource(R.string.import_selected_count, selected.size))
                    }
                },
                navigationIcon = {
                    if (selected.isNotEmpty() || albumWithOptions != null) {
                        CancelSelectionButton {
                            selected = emptySet()
                            albumOptionsId = null
                        }
                    }
                },
                actions = {
                    if (selected.isNotEmpty()) {
                        IconButton(
                            onClick = { requestIndexing(selected, selectedOnly = true) },
                            enabled = processingEnabled,
                        ) {
                            Icon(Icons.Default.Refresh, stringResource(R.string.library_reprocess))
                        }
                    } else if (albumWithOptions == null) {
                        if (tabs[pagerState.currentPage] != MainTab.Albums) {
                            Box {
                                IconButton(
                                    onClick = {
                                        sortMenuExpanded = !sortMenuExpanded
                                        if (sortMenuExpanded) menuExpanded = false
                                    }
                                ) {
                                    Icon(
                                        Icons.Default.FilterList,
                                        contentDescription = stringResource(R.string.library_sort),
                                    )
                                }
                                if (!appSettings.expandableSortMenu)
                                    AnimatedDropdownMenu(
                                        expanded = sortMenuExpanded,
                                        modifier = Modifier.widthIn(min = 240.dp),
                                        showContainer = false,
                                        onDismissRequest = { sortMenuExpanded = false },
                                    ) {
                                        LibrarySort.entries.forEachIndexed { index, sort ->
                                            if (index > 0 && !LocalAlternativeDropdownMenus.current)
                                                Spacer(Modifier.height(8.dp))
                                            StaggeredMenuItem(
                                                order = index,
                                                itemCount = LibrarySort.entries.size,
                                            ) {
                                                FloatingMenuItemSurface(
                                                    modifier = Modifier.heightIn(min = 56.dp)
                                                ) {
                                                    SortMenuOption(
                                                        sort = sort,
                                                        selected = appSettings.librarySort,
                                                        direction =
                                                            appSettings.librarySortDirection,
                                                        iconOnRight =
                                                            LocalAlternativeDropdownMenus.current,
                                                        onSortSelected = onLibrarySortSelected,
                                                        onDirectionSelected =
                                                            onLibrarySortDirectionSelected,
                                                    )
                                                }
                                            }
                                        }
                                    }
                            }
                        }
                        IconButton(onClick = onIndexingHistoryClick) {
                            Icon(
                                Icons.Default.History,
                                contentDescription = stringResource(R.string.indexing_history_open),
                            )
                        }
                        Box(contentAlignment = Alignment.Center) {
                            IconButton(
                                onClick = { requestIndexing(currentMemes.map(Meme::id)) },
                                enabled = currentMemes.isNotEmpty() && processingEnabled,
                            ) {
                                Icon(
                                    Icons.Default.Refresh,
                                    contentDescription = stringResource(R.string.library_reprocess),
                                )
                            }
                            indexingProgress?.let { progress ->
                                CircularProgressIndicator(
                                    progress = { progress.fraction },
                                    modifier = Modifier.size(32.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.inversePrimary,
                                    strokeWidth = 2.dp,
                                )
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
        },
        bottomBar = {
            if (albumWithOptions != null)
                NavigationBar {
                    SelectionAction(
                        stringResource(R.string.albums_rename),
                        Icons.Default.Edit,
                        onClick = {
                            renamedAlbumName = albumWithOptions.name
                            libraryViewModel.clearAlbumRenameError()
                            albumRenameId = albumWithOptions.id
                            albumOptionsId = null
                        },
                    )
                    SelectionAction(
                        stringResource(R.string.albums_delete),
                        Icons.Default.Delete,
                        onClick = {
                            albumDeleteId = albumWithOptions.id
                            albumOptionsId = null
                        },
                    )
                }
            else if (selected.isNotEmpty())
                NavigationBar {
                    SelectionAction(
                        stringResource(R.string.import_select_all),
                        Icons.Default.SelectAll,
                        onClick = { selected = currentMemes.map { it.id }.toSet() },
                    )
                    SelectionAction(
                        stringResource(R.string.albums_add_memes),
                        Icons.Default.Collections,
                        onClick = { albumPickerVisible = true },
                        enabled = albums.isNotEmpty(),
                    )
                    SelectionAction(
                        stringResource(R.string.import_delete),
                        Icons.Default.Delete,
                        onClick = { confirmDelete = true },
                    )
                }
            else
                NavigationBar {
                    tabs.forEachIndexed { index, tab ->
                        NavigationBarItem(
                            selected = pagerState.currentPage == index,
                            onClick = { scope.launch { pagerState.animateScrollToPage(index) } },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(stringResource(tab.title)) },
                            colors =
                                NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primary,
                                    unselectedIconColor = MaterialTheme.colorScheme.primary,
                                    unselectedTextColor = MaterialTheme.colorScheme.primary,
                                ),
                        )
                    }
                }
        },
        floatingActionButton = {
            if (
                tabs[pagerState.currentPage] == MainTab.Albums &&
                    selected.isEmpty() &&
                    albumWithOptions == null
            ) {
                FloatingActionButton(
                    onClick = {
                        albumName = ""
                        libraryViewModel.clearAlbumCreationError()
                        albumDialogVisible = true
                    }
                ) {
                    Icon(Icons.Default.CreateNewFolder, stringResource(R.string.albums_create))
                }
            } else if (tabs[pagerState.currentPage] == MainTab.Home && selected.isEmpty()) {
                val addIconRotation by
                    animateFloatAsState(
                        targetValue = if (menuExpanded) 45f else 0f,
                        animationSpec = tween(DROPDOWN_MENU_ANIMATION_DURATION_MILLIS),
                        label = "importMenuIconRotation",
                    )
                Box {
                    FloatingActionButton(
                        onClick = {
                            menuExpanded = !menuExpanded
                            if (menuExpanded) sortMenuExpanded = false
                        }
                    ) {
                        Icon(
                            Icons.Default.Add,
                            stringResource(
                                if (menuExpanded) R.string.library_import_close_menu
                                else R.string.library_add
                            ),
                            modifier = Modifier.graphicsLayer { rotationZ = addIconRotation },
                        )
                    }
                    ImportSourceMenu(
                        expanded = menuExpanded,
                        onDismiss = { menuExpanded = false },
                        onGallery = {
                            menuExpanded = false
                            scope.launch {
                                delay(DROPDOWN_MENU_ANIMATION_DURATION_MILLIS.toLong())
                                galleryPicker.launch(
                                    PickVisualMediaRequest(
                                        ActivityResultContracts.PickVisualMedia.ImageAndVideo
                                    )
                                )
                            }
                        },
                        onFiles = {
                            menuExpanded = false
                            scope.launch {
                                delay(DROPDOWN_MENU_ANIMATION_DURATION_MILLIS.toLong())
                                filePicker.launch(arrayOf("image/*", "video/*"))
                            }
                        },
                    )
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            AnimatedExpander(expanded = appSettings.expandableSortMenu && sortMenuExpanded) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    Row(
                        modifier =
                            Modifier.fillMaxWidth()
                                .selectableGroup()
                                .padding(
                                    horizontal = AppSpacing.element,
                                    vertical = AppSpacing.element,
                                ),
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.element),
                    ) {
                        LibrarySort.entries.forEach { sort ->
                            SortExpanderOption(
                                sort = sort,
                                selected = sort == appSettings.librarySort,
                                direction = appSettings.librarySortDirection,
                                onClick = {
                                    if (sort == appSettings.librarySort) {
                                        onLibrarySortDirectionSelected(
                                            appSettings.librarySortDirection.next()
                                        )
                                    } else {
                                        onLibrarySortSelected(sort)
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
            if (modelAvailable == false && indexingProgress != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        Modifier.padding(
                            horizontal = AppSpacing.section,
                            vertical = AppSpacing.element,
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.indexing_waiting_for_model),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = onOpenModelSettings,
                            modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.element),
                        ) {
                            Text(stringResource(R.string.indexing_open_model_settings))
                        }
                    }
                }
            }
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = selected.isEmpty() && albumWithOptions == null,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val pageMemes =
                    when (tabs[page]) {
                        MainTab.Home -> sortedMemes
                        MainTab.Favorites -> sortedMemes.filter { it.isFavorite }
                        MainTab.Albums -> emptyList()
                    }
                val pageLoading = memesLoading || (tabs[page] == MainTab.Albums && albumsLoading)
                if (pageLoading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else if (
                    tabs[page] == MainTab.Albums &&
                        visibleSystemAlbums.isEmpty() &&
                        albums.isEmpty()
                ) {
                    EmptyState(
                        message = stringResource(R.string.albums_empty),
                        style = MaterialTheme.typography.titleLarge,
                    )
                } else if (tabs[page] == MainTab.Albums) {
                    val memesById = remember(memes) { memes.associateBy(Meme::id) }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        state = albumsGridState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(visibleSystemAlbums, key = { "system_${it.name}" }) { album ->
                            val cover =
                                when (album) {
                                    SystemAlbum.RecentlyAdded ->
                                        memes
                                            .filter {
                                                it.addedAt.toEpochMilli() >= recentStartMillis
                                            }
                                            .maxByOrNull { it.addedAt }
                                    SystemAlbum.RecentlyUsed ->
                                        memes
                                            .filter {
                                                (it.lastUsedAt?.toEpochMilli() ?: 0L) >=
                                                    recentStartMillis
                                            }
                                            .maxByOrNull { it.lastUsedAt ?: java.time.Instant.MIN }
                                }
                            AlbumGridItem(
                                name = stringResource(album.title),
                                cover = cover,
                                onClick = {
                                    if (albumWithOptions != null) {
                                        albumOptionsId = null
                                    } else {
                                        openedSystemAlbum = album
                                        openedAlbumId = null
                                    }
                                },
                            )
                        }
                        items(albums, key = { "album_${it.id}" }) { album ->
                            AlbumGridItem(
                                name = album.name,
                                cover = album.coverMemeId?.let(memesById::get),
                                onClick = {
                                    if (albumWithOptions != null)
                                        albumOptionsId =
                                            if (albumOptionsId == album.id) null else album.id
                                    else openedAlbumId = album.id
                                },
                                onLongClick = { albumOptionsId = album.id },
                                selected = albumOptionsId == album.id,
                            )
                        }
                    }
                } else if (pageMemes.isNotEmpty()) {
                    LazyVerticalGrid(
                        modifier = Modifier.fillMaxSize(),
                        state =
                            if (tabs[page] == MainTab.Home) homeGridState else favoritesGridState,
                        columns = GridCells.Fixed(3),
                        contentPadding = PaddingValues(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(
                            items = pageMemes,
                            key = { it.id },
                            contentType = { meme ->
                                if (meme.mimeType.startsWith("video/")) "video" else "image"
                            },
                        ) { meme ->
                            Box(
                                Modifier.fillMaxWidth()
                                    .aspectRatio(1f)
                                    .combinedClickable(
                                        onLongClick = { selected = selected + meme.id },
                                        onClick = {
                                            if (selected.isEmpty()) {
                                                openedFromFavorites =
                                                    tabs[page] == MainTab.Favorites
                                                openedFromAlbum = false
                                                openedId = meme.id
                                            } else
                                                selected =
                                                    if (meme.id in selected) selected - meme.id
                                                    else selected + meme.id
                                        },
                                    )
                            ) {
                                MediaThumbnail(
                                    Uri.fromFile(
                                        File(context.filesDir, "memes/${meme.storedFileName}")
                                    ),
                                    meme.mimeType,
                                    Modifier.fillMaxSize(),
                                )
                                MediaIndexingBadge(
                                    status = indexingStatuses[meme.id],
                                    modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp),
                                    onClick =
                                        if (
                                            indexingStatuses[meme.id] == MediaIndexingStatus.Failed
                                        ) {
                                            { libraryViewModel.openIndexingFailure(meme.id) }
                                        } else {
                                            null
                                        },
                                )
                                if (meme.id in selected)
                                    Checkbox(
                                        true,
                                        { selected = selected - meme.id },
                                        modifier = Modifier.align(Alignment.TopEnd),
                                    )
                            }
                        }
                    }
                } else {
                    EmptyState(
                        message = stringResource(tabs[page].message),
                        style = MaterialTheme.typography.titleLarge,
                        supportingText =
                            if (tabs[page] == MainTab.Home) {
                                stringResource(R.string.library_add_hint)
                            } else null,
                        supportingStyle = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SortMenuOption(
    sort: LibrarySort,
    selected: LibrarySort,
    direction: SortDirection,
    iconOnRight: Boolean,
    onSortSelected: (LibrarySort) -> Unit,
    onDirectionSelected: (SortDirection) -> Unit,
) {
    DropdownMenuItem(
        text = {
            val directionIcon: @Composable () -> Unit = {
                Box(Modifier.size(24.dp)) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = sort == selected,
                        enter = fadeIn(tween(DROPDOWN_MENU_ANIMATION_DURATION_MILLIS)),
                        exit = fadeOut(tween(DROPDOWN_MENU_ANIMATION_DURATION_MILLIS)),
                    ) {
                        SortDirectionIcon(direction = direction)
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!iconOnRight) directionIcon()
                Text(
                    text = stringResource(sort.label),
                    modifier = Modifier.weight(1f).basicMarquee(iterations = Int.MAX_VALUE),
                    style = MaterialTheme.typography.titleSmall,
                    color =
                        if (sort == selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                )
                if (iconOnRight) directionIcon()
            }
        },
        onClick = {
            if (sort == selected) onDirectionSelected(direction.next()) else onSortSelected(sort)
        },
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun SortExpanderOption(
    sort: LibrarySort,
    selected: Boolean,
    direction: SortDirection,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val icon =
        when (sort) {
            LibrarySort.AddedAt -> Icons.Default.CalendarToday
            LibrarySort.UsageCount -> Icons.Default.BarChart
            LibrarySort.MediaType -> Icons.Default.PermMedia
        }
    val directionDescription =
        stringResource(
            if (direction == SortDirection.Ascending) R.string.library_sort_ascending
            else R.string.library_sort_descending
        )
    Surface(
        modifier =
            modifier
                .semantics { if (selected) stateDescription = directionDescription }
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        shape = MaterialTheme.shapes.large,
        color =
            if (selected) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surface,
        contentColor =
            if (selected) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.primary,
    ) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .heightIn(min = 112.dp)
                    .padding(horizontal = AppSpacing.caption, vertical = AppSpacing.element),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Top,
        ) {
            Box(Modifier.fillMaxWidth().height(40.dp), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(40.dp))
                if (selected) {
                    Surface(
                        modifier = Modifier.align(Alignment.TopEnd).size(24.dp),
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector =
                                    if (direction == SortDirection.Ascending)
                                        Icons.Default.ArrowUpward
                                    else Icons.Default.ArrowDownward,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(AppSpacing.caption))
            Text(
                text = stringResource(sort.label),
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

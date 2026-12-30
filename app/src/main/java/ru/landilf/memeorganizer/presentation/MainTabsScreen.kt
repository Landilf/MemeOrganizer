package ru.landilf.memeorganizer.presentation

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.album.Album
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingProgress
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingStatus
import ru.landilf.memeorganizer.domain.model.settings.AppSettings
import ru.landilf.memeorganizer.domain.model.settings.LibrarySort
import ru.landilf.memeorganizer.domain.model.settings.SortDirection
import ru.landilf.memeorganizer.presentation.album.AlbumContentsScreen
import ru.landilf.memeorganizer.presentation.common.AnimatedSection
import ru.landilf.memeorganizer.presentation.common.AppCircularProgressIndicator as CircularProgressIndicator
import ru.landilf.memeorganizer.presentation.common.EmptyState
import ru.landilf.memeorganizer.presentation.common.MediaGrid
import ru.landilf.memeorganizer.presentation.common.ViewerTransition
import ru.landilf.memeorganizer.presentation.common.DROPDOWN_MENU_ANIMATION_DURATION_MILLIS
import ru.landilf.memeorganizer.presentation.importing.ImportSourceItems
import ru.landilf.memeorganizer.presentation.importing.ImportSummary
import ru.landilf.memeorganizer.presentation.importing.ImportSummaryDialog
import ru.landilf.memeorganizer.presentation.indexing.ManualIndexingRequest
import ru.landilf.memeorganizer.presentation.indexing.createManualIndexingRequest
import ru.landilf.memeorganizer.presentation.library.LibraryViewModel
import ru.landilf.memeorganizer.presentation.library.LibraryViewer

private const val RECENT_ALBUM_PERIOD_MILLIS = 30L * 24 * 60 * 60 * 1_000

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun MainTabsScreen(
    onSettingsClick: () -> Unit,
    onSearchClick: () -> Unit,
    onIndexingHistoryClick: () -> Unit,
    onOpenModelSettings: () -> Unit,
    onFilesSelected: (List<String>) -> Unit,
    onGallery: () -> Unit,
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
    var menuExpanded by rememberSaveable { mutableStateOf(false) }
    var sortMenuExpanded by rememberSaveable { mutableStateOf(false) }
    var openedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var openedFromFavorites by rememberSaveable { mutableStateOf(false) }
    var openedFromAlbum by rememberSaveable { mutableStateOf(false) }
    var openedAlbumId by rememberSaveable { mutableStateOf<Long?>(null) }
    var openedSystemAlbum by rememberSaveable { mutableStateOf<SystemAlbum?>(null) }
    val sort = appSettings.librarySort
    val direction = appSettings.librarySortDirection
    val library = rememberOrderedLibrary(if (memesLoading) null else memes, sort, direction)
    val homeMemes = library?.home.orEmpty()
    val favorites = library?.favorites.orEmpty()
    // Reset both grids with the new order so neither anchors to a previously visible file.
    val appliedSort = library?.sort ?: sort
    val appliedDirection = library?.direction ?: direction
    val homeGridState =
        rememberSaveable(appliedSort, appliedDirection, saver = LazyGridState.Saver) {
            LazyGridState()
        }
    val favoritesGridState =
        rememberSaveable(appliedSort, appliedDirection, saver = LazyGridState.Saver) {
            LazyGridState()
        }
    val albumsGridState = rememberLazyGridState()
    val albumContentsGridState =
        rememberSaveable(openedAlbumId, openedSystemAlbum, saver = LazyGridState.Saver) {
            LazyGridState()
        }
    var albumDialogVisible by rememberSaveable { mutableStateOf(false) }
    var albumSelection by rememberSaveable { mutableStateOf(emptySet<AlbumSelection>()) }
    var editedAlbumName by rememberSaveable { mutableStateOf("") }
    var albumEditId by rememberSaveable { mutableStateOf<Long?>(null) }
    var albumDeleteIds by rememberSaveable { mutableStateOf(emptySet<Long>()) }
    val selection = rememberMemeSelection()
    val selected = selection.ids
    var selectionResetVersion by rememberSaveable { mutableIntStateOf(0) }
    var selectionDialog by rememberSaveable { mutableStateOf<SelectionDialog?>(null) }
    var manualIndexingRequest by remember { mutableStateOf<ManualIndexingRequest?>(null) }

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
    val albumMemeSelection =
        key(openedAlbumId, openedSystemAlbum) { rememberMemeSelection(selectionResetVersion) }
    val selectedAlbums =
        if (tabs[pagerState.currentPage] == MainTab.Albums) albumSelection else emptySet()
    LaunchedEffect(albums, albumsLoading) {
        if (!albumsLoading && albumSelection.isNotEmpty()) {
            val validIds = albums.mapTo(hashSetOf(), Album::id)
            albumSelection =
                albumSelection.filterTo(linkedSetOf()) {
                    it !is AlbumSelection.Custom || it.id in validIds
                }
        }
    }
    val recentStartMillis = rememberRecentAlbumStart()
    val albumState =
        rememberAlbumSelectionState(
            selectedAlbums,
            memes,
            albums,
            libraryViewModel,
            recentStartMillis,
        )
    val albumSelected = selectedAlbums.isNotEmpty()
    val albumTargets = albumState.targets
    val albumMemesState by libraryViewModel.albumMemes.collectAsStateWithLifecycle()
    val albumMemes =
        albumMemesState.memes.takeIf { albumMemesState.albumId == openedAlbumId }.orEmpty()
    val openedAlbum = albums.firstOrNull { it.id == openedAlbumId }
    val systemAlbumMemes =
        remember(memes, openedSystemAlbum, recentStartMillis) {
            when (openedSystemAlbum) {
                SystemAlbum.RecentlyAdded -> memes.recentlyAdded(recentStartMillis)
                SystemAlbum.RecentlyUsed -> memes.recentlyUsed(recentStartMillis)
                null -> emptyList()
            }
        }
    LaunchedEffect(pagerState.currentPage) {
        if (tabs[pagerState.currentPage] != MainTab.Albums) albumSelection = emptySet()
    }
    val albumToEdit = albums.firstOrNull { it.id == albumEditId }
    fun requestAlbumEdit(album: Album) {
        libraryViewModel.clearAlbumEditError()
        editedAlbumName = album.name
        albumEditId = album.id
        albumSelection = emptySet()
    }
    fun requestAlbumDeletion(ids: Set<Long>) {
        albumDeleteIds = ids
    }
    fun requestIndexing(ids: Collection<Long>, selectedOnly: Boolean = false) {
        manualIndexingRequest = createManualIndexingRequest(ids, indexingStatuses, selectedOnly)
    }
    val processingEnabled = !manualIndexingInProgress && indexingProgress == null
    LaunchedEffect(openedAlbumId) {
        openedAlbumId?.let(libraryViewModel::openAlbum) ?: libraryViewModel.closeAlbum()
    }
    LibraryDeleteError(libraryViewModel)
    LibraryIndexingDialogs(
        libraryViewModel,
        manualIndexingRequest,
        onDismissRequest = { manualIndexingRequest = null },
        onScheduled = {
            albumSelection = emptySet()
            selection.clear()
            selectionResetVersion++
        },
    )
    ViewerTransition(
        openedId,
        viewer = { id ->
            val viewerMemes =
                when {
                    openedFromAlbum -> albumMemes
                    openedSystemAlbum != null -> systemAlbumMemes
                    openedFromFavorites -> favorites
                    else -> homeMemes
                }
            LibraryViewer(
                memes = viewerMemes,
                selection =
                    if (openedFromAlbum || openedSystemAlbum != null) albumMemeSelection
                    else selection,
                initialId = id,
                viewModel = libraryViewModel,
                onBack = { openedId = null },
                currentAlbumId = if (openedFromAlbum) openedAlbumId else null,
            )
        },
    ) {
        LibraryAlbumDialogs(
            libraryViewModel,
            albumDialogVisible,
            albumToEdit,
            albumDeleteIds,
            onCloseCreate = { albumDialogVisible = false },
            editedAlbumName = editedAlbumName,
            onEditInput = { editedAlbumName = it },
            onCloseEdit = { albumEditId = null },
            onCloseDelete = { albumDeleteIds = emptySet() },
            onDeleted = { ids ->
                if (openedAlbumId in ids) openedAlbumId = null
                albumSelection =
                    albumSelection.filterTo(linkedSetOf()) {
                        it !is AlbumSelection.Custom || it.id !in ids
                    }
            },
        )
        val systemAlbum = openedSystemAlbum
        if (openedAlbum != null || systemAlbum != null) {
            val contents = if (openedAlbum != null) albumMemes else systemAlbumMemes
            AlbumContentsScreen(
                title = openedAlbum?.name ?: stringResource(requireNotNull(systemAlbum).title),
                gridState = albumContentsGridState,
                selection = albumMemeSelection,
                memes = contents,
                loading =
                    (openedAlbum != null &&
                        (albumMemesState.albumId != openedAlbum.id ||
                            albumMemesState.memes == null)),
                indexingStatuses = indexingStatuses,
                onBack = {
                    if (openedAlbum != null) openedAlbumId = null else openedSystemAlbum = null
                    openedFromAlbum = false
                },
                onMemeClick = { meme ->
                    openedFromAlbum = openedAlbum != null
                    openedFromFavorites = false
                    openedId = meme.id
                },
                onIndexingFailure = libraryViewModel::openIndexingFailure,
                album = openedAlbum,
                onEditAlbum = ::requestAlbumEdit,
                onDeleteAlbum = { requestAlbumDeletion(setOf(it.id)) },
                onRemoveMemes =
                    openedAlbum?.let { album ->
                        { ids -> libraryViewModel.removeMemesFromAlbum(album.id, ids) }
                    },
                onProcessAll = { requestIndexing(contents.map(Meme::id)) },
                onProcessSelected = { requestIndexing(it, selectedOnly = true) },
                processingEnabled = processingEnabled,
            )
            return@ViewerTransition
        }
        LibrarySelectionDialogs(selectionDialog, libraryViewModel, selection) {
            selectionDialog = null
        }
        BackHandler(enabled = selected.isNotEmpty() || albumSelected) {
            selection.clear()
            albumSelection = emptySet()
        }
        BackHandler(enabled = sortMenuExpanded || menuExpanded) {
            sortMenuExpanded = false
            menuExpanded = false
        }
        val pickFiles = rememberLibraryFilePicker(onFilesSelected)
        val currentMemes =
            when (tabs[pagerState.currentPage]) {
                MainTab.Home -> homeMemes
                MainTab.Favorites -> favorites
                MainTab.Albums -> emptyList()
            }
        summary?.let { ImportSummaryDialog(it, onSummaryShown) }

        val hasItems = if (albumSelected) albumState.hasItems else currentMemes.isNotEmpty()
        var awaitingAlbumIds by remember(albumSelection) { mutableStateOf(false) }
        LaunchedEffect(awaitingAlbumIds, albumTargets, processingEnabled) {
            if (awaitingAlbumIds && (albumTargets != null || !processingEnabled)) {
                awaitingAlbumIds = false
                if (processingEnabled && albumTargets != null) requestIndexing(albumTargets)
            }
        }
        val queuePaused by libraryViewModel.indexingQueuePaused.collectAsStateWithLifecycle()
        val modelAvailable by libraryViewModel.modelAvailable.collectAsStateWithLifecycle()
        val window = LocalWindowInfo.current.containerSize
        val landscape = window.width > window.height
        var sortAnchor by remember(window) { mutableStateOf<Rect?>(null) }
        var importAnchor by remember(window) { mutableStateOf<Rect?>(null) }
        val sortAnchorModifier =
            if (landscape) Modifier.onGloballyPositioned { sortAnchor = it.boundsInRoot() }
            else null
        val importAnchorModifier =
            if (landscape) Modifier.onGloballyPositioned { importAnchor = it.boundsInRoot() }
            else null
        fun dismissThen(action: () -> Unit) {
            menuExpanded = false
            scope.launch {
                delay(DROPDOWN_MENU_ANIMATION_DURATION_MILLIS.toLong())
                action()
            }
        }
        val importGallery: () -> Unit = { dismissThen(onGallery) }
        val importFiles: () -> Unit = { dismissThen(pickFiles) }
        Box(Modifier.fillMaxSize()) {
            Scaffold(
                topBar = {
                    LibraryTopBar(
                        albumName = albumState.title,
                        selectionCount = selected.size,
                        albumsTab = tabs[pagerState.currentPage] == MainTab.Albums,
                        hasItems = hasItems,
                        processingEnabled = processingEnabled,
                        indexingProgress = indexingProgress,
                        appSettings = appSettings,
                        sortMenuExpanded = sortMenuExpanded,
                        overlayAnchor = sortAnchorModifier,
                        onSortMenuChange = {
                            sortMenuExpanded = it
                            if (it) menuExpanded = false
                        },
                        onLibrarySortSelected = onLibrarySortSelected,
                        onLibrarySortDirectionSelected = onLibrarySortDirectionSelected,
                        onCancelSelection = {
                            selection.clear()
                            albumSelection = emptySet()
                        },
                        onProcessSelection = { requestIndexing(selected, selectedOnly = true) },
                        onProcessAll = {
                            when {
                                !albumSelected -> requestIndexing(currentMemes.map(Meme::id))
                                albumTargets != null -> requestIndexing(albumTargets)
                                else -> awaitingAlbumIds = true
                            }
                        },
                        onIndexingHistoryClick = onIndexingHistoryClick,
                        onSearchClick = onSearchClick,
                        onSettingsClick = onSettingsClick,
                    )
                },
                bottomBar = {
                    LibraryBottomBar(
                        currentPage = pagerState.currentPage,
                        onPageSelected = { index ->
                            scope.launch { pagerState.animateScrollToPage(index) }
                        },
                        albumCount = selectedAlbums.size,
                        deletableAlbumIds = albumState.customIds,
                        albumWithOptions = albumState.editable,
                        onEdit = ::requestAlbumEdit,
                        onDeleteAlbum = ::requestAlbumDeletion,
                        hasSelection = selected.isNotEmpty(),
                        onSelectAll = {
                            selection.replace(currentMemes.mapTo(linkedSetOf(), Meme::id))
                        },
                        onAddToAlbum = { selectionDialog = SelectionDialog.AddToAlbum },
                        onDeleteSelection = { selectionDialog = SelectionDialog.Delete },
                    )
                },
                floatingActionButton = {
                    LibraryAddButton(
                        tab = tabs[pagerState.currentPage],
                        selecting = selected.isNotEmpty() || albumSelected,
                        menuExpanded = menuExpanded,
                        overlayAnchor = importAnchorModifier,
                        onMenuChange = {
                            menuExpanded = it
                            if (it) sortMenuExpanded = false
                        },
                        onCreate = {
                            libraryViewModel.clearAlbumCreationError()
                            albumDialogVisible = true
                        },
                        onGallery = importGallery,
                        onFiles = importFiles,
                    )
                },
            ) { padding ->
                Column(Modifier.fillMaxSize().padding(padding)) {
                    LibrarySortPanel(
                        appSettings,
                        sortMenuExpanded,
                        onLibrarySortSelected,
                        onLibrarySortDirectionSelected,
                    )
                    val waitingForModel = modelAvailable == false
                    AnimatedSection {
                        if (indexingProgress != null && (waitingForModel || queuePaused)) {
                            IndexingPausedBanner(
                                waitingForModel,
                                onOpenModelSettings,
                                onIndexingHistoryClick,
                            )
                        }
                    }
                    HorizontalPager(
                        state = pagerState,
                        userScrollEnabled = selected.isEmpty() && !albumSelected,
                        modifier = Modifier.fillMaxSize(),
                    ) { page ->
                        val pageMemes =
                            when (tabs[page]) {
                                MainTab.Home -> homeMemes
                                MainTab.Favorites -> favorites
                                MainTab.Albums -> emptyList()
                            }
                        val pageLoading =
                            memesLoading ||
                                (if (tabs[page] == MainTab.Albums) albumsLoading else library == null)
                        if (pageLoading) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        } else if (tabs[page] == MainTab.Albums) {
                            LibraryAlbumsGrid(
                                albums,
                                memes,
                                albumsGridState,
                                appSettings,
                                recentStartMillis,
                                selectedAlbums,
                                onToggle = { target ->
                                    albumSelection =
                                        if (target in albumSelection) albumSelection - target
                                        else albumSelection + target
                                },
                                onOpen = { openedAlbumId = it },
                                onOpenSystem = {
                                    openedSystemAlbum = it
                                    openedAlbumId = null
                                },
                            )
                        } else {
                            LibraryMemePage(
                                tabs[page],
                                pageMemes,
                                memes.isNotEmpty(),
                                if (tabs[page] == MainTab.Home) homeGridState else favoritesGridState,
                                selection,
                                indexingStatuses,
                                libraryViewModel::openIndexingFailure,
                            ) { meme ->
                                openedFromFavorites = tabs[page] == MainTab.Favorites
                                openedFromAlbum = false
                                openedId = meme.id
                            }
                        }
                    }
                }
            }
            if (landscape && menuExpanded) {
                importAnchor?.let { anchor ->
                    LibraryMenuOverlay(anchor, above = true, onDismiss = { menuExpanded = false }) {
                        ImportSourceItems(importGallery, importFiles)
                    }
                }
            } else if (landscape && sortMenuExpanded && !appSettings.expandableSortMenu) {
                sortAnchor?.let { anchor ->
                    LibraryMenuOverlay(anchor, above = false, onDismiss = { sortMenuExpanded = false }) {
                        LibrarySortMenuItems(
                            appSettings,
                            onLibrarySortSelected,
                            onLibrarySortDirectionSelected,
                        )
                    }
                }
            }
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
                    if (tab == MainTab.Home && hasMedia) R.string.library_all_hidden else tab.message
                ),
            style = MaterialTheme.typography.titleLarge,
            supportingText =
                when (tab) {
                    MainTab.Home ->
                        stringResource(
                            if (hasMedia) R.string.library_all_hidden_hint else R.string.library_add_hint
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

@Composable
private fun rememberLibraryFilePicker(onFilesSelected: (List<String>) -> Unit): () -> Unit {
    val context = LocalContext.current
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

    val filePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
            acceptUris(it)
        }
    return { filePicker.launch(arrayOf("image/*", "video/*")) }
}

@Composable
private fun rememberOrderedLibrary(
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
private fun rememberRecentAlbumStart(): Long {
    val now by
        produceState(System.currentTimeMillis()) {
            while (true) {
                delay(60_000)
                value = System.currentTimeMillis()
            }
        }
    return now - RECENT_ALBUM_PERIOD_MILLIS
}

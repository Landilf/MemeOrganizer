package ru.landilf.memeorganizer.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.domain.model.album.Album
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingProgress
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingStatus
import ru.landilf.memeorganizer.domain.model.settings.AppSettings
import ru.landilf.memeorganizer.domain.model.settings.LibrarySort
import ru.landilf.memeorganizer.domain.model.settings.SortDirection
import ru.landilf.memeorganizer.presentation.album.AlbumContentsScreen
import ru.landilf.memeorganizer.presentation.common.AnimatedSection
import ru.landilf.memeorganizer.presentation.common.DROPDOWN_MENU_ANIMATION_DURATION_MILLIS
import ru.landilf.memeorganizer.presentation.common.ViewerTransition
import ru.landilf.memeorganizer.presentation.importing.ImportSourceItems
import ru.landilf.memeorganizer.presentation.importing.ImportSummary
import ru.landilf.memeorganizer.presentation.importing.ImportSummaryDialog
import ru.landilf.memeorganizer.presentation.indexing.ManualIndexingRequest
import ru.landilf.memeorganizer.presentation.indexing.createManualIndexingRequest
import ru.landilf.memeorganizer.presentation.library.LibraryViewModel
import ru.landilf.memeorganizer.presentation.library.LibraryViewer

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
    var state by rememberSaveable { mutableStateOf(MainTabsState()) }
    val openedAlbumId = state.albumId
    val openedSystemAlbum = state.systemAlbum
    val sort = appSettings.librarySort
    val direction = appSettings.librarySortDirection
    val library = rememberOrderedLibrary(if (memesLoading) null else memes, sort, direction)
    val grids = rememberLibraryGridStates(library, appSettings)
    val albumContentsGridState =
        rememberSaveable(openedAlbumId, openedSystemAlbum, saver = LazyGridState.Saver) {
            LazyGridState()
        }
    var albumAction by rememberSaveable { mutableStateOf<AlbumAction?>(null) }
    var albumSelection by rememberSaveable { mutableStateOf(emptySet<AlbumSelection>()) }
    val selection = rememberMemeSelection()
    val selected = selection.ids
    var selectionResetVersion by rememberSaveable { mutableIntStateOf(0) }
    var selectionDialog by rememberSaveable { mutableStateOf<SelectionDialog?>(null) }
    var manualIndexingRequest by remember { mutableStateOf<ManualIndexingRequest?>(null) }

    var menu by rememberLibraryMenu(tabs[pagerState.currentPage], selected.isNotEmpty(), state)
    val menuExpanded = menu == LibraryMenu.Import
    val sortMenuExpanded = menu == LibraryMenu.Sort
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
    val systemAlbumMemes = rememberSystemAlbum(memes, openedSystemAlbum, recentStartMillis)
    LaunchedEffect(pagerState.currentPage) {
        if (tabs[pagerState.currentPage] != MainTab.Albums) albumSelection = emptySet()
    }
    fun requestAlbumEdit(album: Album) {
        libraryViewModel.clearAlbumEditError()
        albumAction = AlbumAction.Edit(album.id, album.name)
        albumSelection = emptySet()
    }
    fun requestAlbumDeletion(ids: Set<Long>) {
        albumAction = AlbumAction.Delete(ids)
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
        state.memeId,
        viewer = { id ->
            val viewerMemes =
                when (state.viewerTab) {
                    MainTab.Albums ->
                        if (openedSystemAlbum != null) systemAlbumMemes.orEmpty() else albumMemes
                    else -> library.memesFor(state.viewerTab)
                }
            LibraryViewer(
                memes = viewerMemes,
                selection =
                    if (state.viewerTab == MainTab.Albums) albumMemeSelection else selection,
                initialId = id,
                viewModel = libraryViewModel,
                onBack = { state = state.closeViewer() },
                currentAlbumId = openedAlbumId,
            )
        },
    ) {
        LibraryAlbumDialogs(
            libraryViewModel,
            albums,
            albumAction,
            onActionChange = { albumAction = it },
            onDeleted = { ids ->
                if (openedAlbumId in ids) state = MainTabsState()
                albumSelection =
                    albumSelection.filterTo(linkedSetOf()) {
                        it !is AlbumSelection.Custom || it.id !in ids
                    }
            },
        )
        val systemAlbum = openedSystemAlbum
        if (openedAlbum != null || systemAlbum != null) {
            val contents = if (openedAlbum != null) albumMemes else systemAlbumMemes.orEmpty()
            AlbumContentsScreen(
                title = openedAlbum?.name ?: stringResource(requireNotNull(systemAlbum).title),
                gridState = albumContentsGridState,
                selection = albumMemeSelection,
                memes = contents,
                loading =
                    (systemAlbum != null && systemAlbumMemes == null) ||
                        (openedAlbum != null &&
                            (albumMemesState.albumId != openedAlbum.id ||
                                albumMemesState.memes == null)),
                indexingStatuses = indexingStatuses,
                onBack = { state = MainTabsState() },
                onMemeClick = { state = state.openViewer(it.id, MainTab.Albums) },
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
        BackHandler(enabled = menu != null) { menu = null }
        val pickFiles = rememberLibraryFilePicker(onFilesSelected)
        val currentMemes = library.memesFor(tabs[pagerState.currentPage])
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
        fun dismissThen(action: () -> Unit) {
            menu = null
            scope.launch {
                delay(DROPDOWN_MENU_ANIMATION_DURATION_MILLIS.milliseconds)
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
                        onOverlayAnchor = if (landscape) ({ sortAnchor = it }) else null,
                        onSortMenuChange = { menu = if (it) LibraryMenu.Sort else null },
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
                        onOverlayAnchor = if (landscape) ({ importAnchor = it }) else null,
                        onMenuChange = { menu = if (it) LibraryMenu.Import else null },
                        onCreate = {
                            libraryViewModel.clearAlbumCreationError()
                            albumAction = AlbumAction.Create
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
                    LibraryPager(
                        pagerState,
                        grids,
                        library.takeUnless { memesLoading },
                        hasMedia = memes.isNotEmpty(),
                        albumsLoading = memesLoading || albumsLoading,
                        albumSelected = albumSelected,
                        selection = selection,
                        indexingStatuses = indexingStatuses,
                        onIndexingFailure = libraryViewModel::openIndexingFailure,
                        onOpen = { id, tab -> state = state.openViewer(id, tab) },
                    ) {
                        LibraryAlbumsGrid(
                            albums,
                            memes,
                            grids.albums,
                            appSettings,
                            recentStartMillis,
                            selectedAlbums,
                            onToggle = { target ->
                                albumSelection =
                                    if (target in albumSelection) albumSelection - target
                                    else albumSelection + target
                            },
                            onOpen = { state = state.openAlbum(it) },
                            onOpenSystem = { state = state.openSystemAlbum(it) },
                        )
                    }
                }
            }
            if (landscape && menuExpanded) {
                importAnchor?.let { anchor ->
                    LibraryMenuOverlay(anchor, above = true, onDismiss = { menu = null }) {
                        ImportSourceItems(importGallery, importFiles)
                    }
                }
            } else if (landscape && sortMenuExpanded && !appSettings.expandableSortMenu) {
                sortAnchor?.let { anchor ->
                    LibraryMenuOverlay(anchor, above = false, onDismiss = { menu = null }) {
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

package ru.landilf.memeorganizer.presentation

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOn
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
import ru.landilf.memeorganizer.presentation.common.AppCircularProgressIndicator as CircularProgressIndicator
import ru.landilf.memeorganizer.presentation.common.ButtonLabel
import ru.landilf.memeorganizer.presentation.common.DROPDOWN_MENU_ANIMATION_DURATION_MILLIS
import ru.landilf.memeorganizer.presentation.common.EmptyState
import ru.landilf.memeorganizer.presentation.common.MediaGrid
import ru.landilf.memeorganizer.presentation.importing.ImportSourceMenu
import ru.landilf.memeorganizer.presentation.importing.ImportSummary
import ru.landilf.memeorganizer.presentation.importing.ImportSummaryDialog
import ru.landilf.memeorganizer.presentation.indexing.ManualIndexingRequest
import ru.landilf.memeorganizer.presentation.indexing.createManualIndexingRequest
import ru.landilf.memeorganizer.presentation.library.LibraryViewModel
import ru.landilf.memeorganizer.presentation.library.LibraryViewer
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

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
    val context = LocalContext.current
    var menuExpanded by rememberSaveable { mutableStateOf(false) }
    var sortMenuExpanded by rememberSaveable { mutableStateOf(false) }
    var openedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var openedFromFavorites by rememberSaveable { mutableStateOf(false) }
    var openedFromAlbum by rememberSaveable { mutableStateOf(false) }
    var openedAlbumId by rememberSaveable { mutableStateOf<Long?>(null) }
    var openedSystemAlbum by rememberSaveable { mutableStateOf<SystemAlbum?>(null) }
    val sort = appSettings.librarySort
    val direction = appSettings.librarySortDirection
    val loadedMemes = if (memesLoading) null else memes
    val library by
        produceState<OrderedLibrary?>(null, loadedMemes, sort, direction) {
            if (loadedMemes == null) return@produceState
            value =
                withContext(Dispatchers.Default) { OrderedLibrary(loadedMemes, sort, direction) }
        }
    val sortedMemes = library?.all.orEmpty()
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
    var renamedAlbumName by rememberSaveable { mutableStateOf("") }
    var albumRenameId by rememberSaveable { mutableStateOf<Long?>(null) }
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
    val albumMemesState by libraryViewModel.albumMemes.collectAsStateWithLifecycle()
    val albumMemes =
        albumMemesState.memes.takeIf { albumMemesState.albumId == openedAlbumId }.orEmpty()
    val openedAlbum = albums.firstOrNull { it.id == openedAlbumId }
    val recentStartMillis = System.currentTimeMillis() - RECENT_ALBUM_PERIOD_MILLIS
    val systemAlbumMemes =
        when (openedSystemAlbum) {
            SystemAlbum.RecentlyAdded -> memes.recentlyAdded(recentStartMillis)
            SystemAlbum.RecentlyUsed -> memes.recentlyUsed(recentStartMillis)
            null -> emptyList()
        }
    val albumTargets: Set<Long>? =
        if (albumSelected) {
            key(selectedAlbums) {
                val membership =
                    remember(memes, selectedAlbums) {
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
    LaunchedEffect(pagerState.currentPage) {
        if (tabs[pagerState.currentPage] != MainTab.Albums) albumSelection = emptySet()
    }
    val albumToRename = albums.firstOrNull { it.id == albumRenameId }
    fun requestAlbumRename(album: Album) {
        libraryViewModel.clearAlbumRenameError()
        renamedAlbumName = album.name
        albumRenameId = album.id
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
    if (openedId != null) {
        val viewerMemes =
            when {
                openedFromAlbum -> albumMemes
                openedSystemAlbum != null -> systemAlbumMemes
                openedFromFavorites -> favorites
                else -> sortedMemes
            }
        LibraryViewer(
            memes = viewerMemes,
            selection =
                if (openedFromAlbum || openedSystemAlbum != null) albumMemeSelection else selection,
            initialId = openedId!!,
            viewModel = libraryViewModel,
            onBack = { openedId = null },
            currentAlbumId = if (openedFromAlbum) openedAlbumId else null,
        )
        return
    }
    LibraryAlbumDialogs(
        libraryViewModel,
        albumDialogVisible,
        albumToRename,
        albumDeleteIds,
        onCloseCreate = { albumDialogVisible = false },
        renamedAlbumName = renamedAlbumName,
        onRenameInput = { renamedAlbumName = it },
        onCloseRename = { albumRenameId = null },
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
                    (albumMemesState.albumId != openedAlbum.id || albumMemesState.memes == null)),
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
            onRenameAlbum = ::requestAlbumRename,
            onDeleteAlbum = { requestAlbumDeletion(setOf(it.id)) },
            onRemoveMemes =
                openedAlbum?.let { album ->
                    { ids -> libraryViewModel.removeMemesFromAlbum(album.id, ids) }
                },
            onProcessAll = { requestIndexing(contents.map(Meme::id)) },
            onProcessSelected = { requestIndexing(it, selectedOnly = true) },
            processingEnabled = processingEnabled,
        )
        return
    }
    LibrarySelectionDialogs(selectionDialog, libraryViewModel, selection) { selectionDialog = null }
    BackHandler(enabled = selected.isNotEmpty() || albumSelected) {
        selection.clear()
        albumSelection = emptySet()
    }
    BackHandler(enabled = sortMenuExpanded || menuExpanded) {
        sortMenuExpanded = false
        menuExpanded = false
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

    val filePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
            acceptUris(it)
        }
    val currentMemes =
        when (tabs[pagerState.currentPage]) {
            MainTab.Home -> sortedMemes
            MainTab.Favorites -> favorites
            MainTab.Albums -> emptyList()
        }
    summary?.let { ImportSummaryDialog(it, onSummaryShown) }

    // A fresh Room subscription has no value yet, which is different from an empty album.
    val hasItems =
        when {
            !albumSelected -> currentMemes.isNotEmpty()
            albumTargets != null -> albumTargets.isNotEmpty()
            else ->
                remember(albumSelection, albums, memes) {
                    albums.any { it.id in customIds && it.coverMemeId != null } ||
                        (SystemAlbum.RecentlyAdded in selectedAlbums &&
                            memes.any { it.addedAt.toEpochMilli() >= recentStartMillis }) ||
                        (SystemAlbum.RecentlyUsed in selectedAlbums &&
                            memes.any {
                                (it.lastUsedAt?.toEpochMilli() ?: 0L) >= recentStartMillis
                            })
                }
        }
    var awaitingAlbumIds by remember(albumSelection) { mutableStateOf(false) }
    LaunchedEffect(awaitingAlbumIds, albumTargets, processingEnabled) {
        if (awaitingAlbumIds && (albumTargets != null || !processingEnabled)) {
            awaitingAlbumIds = false
            if (processingEnabled && albumTargets != null) requestIndexing(albumTargets)
        }
    }
    val queuePaused by libraryViewModel.indexingQueuePaused.collectAsStateWithLifecycle()
    val modelAvailable by libraryViewModel.modelAvailable.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            LibraryTopBar(
                albumName = albumTitle,
                selectionCount = selected.size,
                albumsTab = tabs[pagerState.currentPage] == MainTab.Albums,
                hasItems = hasItems,
                processingEnabled = processingEnabled,
                indexingProgress = indexingProgress,
                appSettings = appSettings,
                sortMenuExpanded = sortMenuExpanded,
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
                deletableAlbumIds = customIds,
                albumWithOptions = albumWithOptions,
                onRename = ::requestAlbumRename,
                onDeleteAlbum = ::requestAlbumDeletion,
                hasSelection = selected.isNotEmpty(),
                onSelectAll = { selection.replace(currentMemes.mapTo(linkedSetOf(), Meme::id)) },
                onAddToAlbum = { selectionDialog = SelectionDialog.AddToAlbum },
                onDeleteSelection = { selectionDialog = SelectionDialog.Delete },
            )
        },
        floatingActionButton = {
            if (
                tabs[pagerState.currentPage] == MainTab.Albums &&
                    selected.isEmpty() &&
                    !albumSelected
            ) {
                FloatingActionButton(
                    onClick = {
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
                                onGallery()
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
            LibrarySortPanel(
                appSettings,
                sortMenuExpanded,
                onLibrarySortSelected,
                onLibrarySortDirectionSelected,
            )
            val waitingForModel = modelAvailable == false
            if (indexingProgress != null && (waitingForModel || queuePaused)) {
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
                            text =
                                if (waitingForModel)
                                    stringResource(R.string.indexing_waiting_for_model)
                                else
                                    stringResource(
                                        R.string.indexing_paused_hint,
                                        stringResource(R.string.indexing_resume),
                                    ),
                            style = MaterialTheme.typography.bodyMedium,
                            color =
                                if (waitingForModel) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick =
                                if (waitingForModel) onOpenModelSettings
                                else onIndexingHistoryClick,
                            modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.element),
                        ) {
                            ButtonLabel(
                                stringResource(
                                    if (waitingForModel) R.string.indexing_open_model_settings
                                    else R.string.indexing_history_open
                                )
                            )
                        }
                    }
                }
            }
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = selected.isEmpty() && !albumSelected,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val pageMemes =
                    when (tabs[page]) {
                        MainTab.Home -> sortedMemes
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
                } else if (pageMemes.isNotEmpty()) {
                    MediaGrid(
                        modifier = Modifier.fillMaxSize(),
                        state =
                            if (tabs[page] == MainTab.Home) homeGridState else favoritesGridState,
                    ) {
                        items(
                            items = pageMemes,
                            key = { it.id },
                            contentType = { meme ->
                                if (meme.mimeType.startsWith("video/")) "video" else "image"
                            },
                        ) { meme ->
                            val open = {
                                openedFromFavorites = tabs[page] == MainTab.Favorites
                                openedFromAlbum = false
                                openedId = meme.id
                            }
                            LibraryMemeTile(
                                meme,
                                selection,
                                indexingStatuses[meme.id],
                                libraryViewModel::openIndexingFailure,
                                open,
                            )
                        }
                    }
                } else {
                    EmptyState(
                        message = stringResource(tabs[page].message),
                        style = MaterialTheme.typography.titleLarge,
                        supportingText =
                            when (tabs[page]) {
                                MainTab.Home -> stringResource(R.string.library_add_hint)
                                MainTab.Favorites -> stringResource(R.string.favorites_add_hint)
                                MainTab.Albums -> null
                            },
                    )
                }
            }
        }
    }
}

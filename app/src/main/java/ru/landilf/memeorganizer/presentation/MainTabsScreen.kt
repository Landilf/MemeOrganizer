package ru.landilf.memeorganizer.presentation

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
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
import ru.landilf.memeorganizer.presentation.common.AppCircularProgressIndicator as CircularProgressIndicator
import ru.landilf.memeorganizer.presentation.common.DROPDOWN_MENU_ANIMATION_DURATION_MILLIS
import ru.landilf.memeorganizer.presentation.common.EmptyState
import ru.landilf.memeorganizer.presentation.common.MediaIndexingBadge
import ru.landilf.memeorganizer.presentation.common.MediaThumbnail
import ru.landilf.memeorganizer.presentation.importing.ImportSourceMenu
import ru.landilf.memeorganizer.presentation.importing.ImportSummary
import ru.landilf.memeorganizer.presentation.importing.ImportSummaryDialog
import ru.landilf.memeorganizer.presentation.indexing.ManualIndexingRequest
import ru.landilf.memeorganizer.presentation.indexing.createManualIndexingRequest
import ru.landilf.memeorganizer.presentation.library.AlbumPickerDialog
import ru.landilf.memeorganizer.presentation.library.DeleteMemesConfirmationDialog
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
    var albumOptionsId by rememberSaveable { mutableStateOf<Long?>(null) }
    var renamedAlbumName by rememberSaveable { mutableStateOf("") }
    var albumRenameId by rememberSaveable { mutableStateOf<Long?>(null) }
    var albumDeleteId by rememberSaveable { mutableStateOf<Long?>(null) }
    var selected by rememberMemeSelection()
    var selectionResetVersion by rememberSaveable { mutableIntStateOf(0) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var manualIndexingRequest by remember { mutableStateOf<ManualIndexingRequest?>(null) }
    val deleteError by libraryViewModel.deleteError.collectAsStateWithLifecycle()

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
    val albumMemesState by libraryViewModel.albumMemes.collectAsStateWithLifecycle()
    val albumMemes =
        albumMemesState.memes.takeIf { albumMemesState.albumId == openedAlbumId }.orEmpty()
    val openedAlbum = albums.firstOrNull { it.id == openedAlbumId }
    val sortedMemes =
        remember(memes, appSettings.librarySort, appSettings.librarySortDirection) {
            memes.sortedByPreference(appSettings.librarySort, appSettings.librarySortDirection)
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
    LibraryIndexingDialogs(
        libraryViewModel,
        manualIndexingRequest,
        onDismissRequest = { manualIndexingRequest = null },
        onScheduled = {
            selected = emptySet()
            selectionResetVersion++
        },
    )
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
    LibraryAlbumDialogs(
        libraryViewModel,
        albumDialogVisible,
        albumToRename,
        albumToDelete,
        onCloseCreate = { albumDialogVisible = false },
        renamedAlbumName = renamedAlbumName,
        onRenameInput = { renamedAlbumName = it },
        onCloseRename = { albumRenameId = null },
        onCloseDelete = { albumDeleteId = null },
        onDeleted = { if (openedAlbumId == it) openedAlbumId = null },
    )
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
            LibraryTopBar(
                albumName = albumWithOptions?.name,
                selectionCount = selected.size,
                showSort = tabs[pagerState.currentPage] != MainTab.Albums,
                hasItems = currentMemes.isNotEmpty(),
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
                    selected = emptySet()
                    albumOptionsId = null
                },
                onProcessSelection = { requestIndexing(selected, selectedOnly = true) },
                onProcessAll = { requestIndexing(currentMemes.map(Meme::id)) },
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
                albumWithOptions = albumWithOptions,
                onRename = {
                    libraryViewModel.clearAlbumRenameError()
                    renamedAlbumName = it.name
                    albumRenameId = it.id
                    albumOptionsId = null
                },
                onDeleteAlbum = {
                    albumDeleteId = it.id
                    albumOptionsId = null
                },
                hasSelection = selected.isNotEmpty(),
                hasAlbums = albums.isNotEmpty(),
                onSelectAll = { selected = currentMemes.map { it.id }.toSet() },
                onAddToAlbum = { albumPickerVisible = true },
                onDeleteSelection = { confirmDelete = true },
            )
        },
        floatingActionButton = {
            if (
                tabs[pagerState.currentPage] == MainTab.Albums &&
                    selected.isEmpty() &&
                    albumWithOptions == null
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
            LibrarySortPanel(
                appSettings,
                sortMenuExpanded,
                onLibrarySortSelected,
                onLibrarySortDirectionSelected,
            )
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
                } else if (tabs[page] == MainTab.Albums) {
                    LibraryAlbumsGrid(
                        albums,
                        memes,
                        albumsGridState,
                        appSettings,
                        recentStartMillis,
                        albumWithOptions?.id,
                        onSelect = { albumOptionsId = it },
                        onOpen = { openedAlbumId = it },
                        onOpenSystem = {
                            openedSystemAlbum = it
                            openedAlbumId = null
                        },
                    )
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

@Composable
internal fun rememberMemeSelection(resetVersion: Int = 0) =
    rememberSaveable(
        resetVersion,
        stateSaver = androidx.compose.runtime.saveable.Saver<Set<Long>, LongArray>(
            save = { it.toLongArray() },
            restore = { it.toSet() },
        ),
    ) { mutableStateOf(emptySet<Long>()) }

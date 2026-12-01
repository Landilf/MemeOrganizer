package ru.landilf.memeorganizer.presentation

import ru.landilf.memeorganizer.presentation.common.AppCircularProgressIndicator as CircularProgressIndicator
import ru.landilf.memeorganizer.presentation.common.AppLinearProgressIndicator as LinearProgressIndicator
import ru.landilf.memeorganizer.presentation.common.AppSwitch
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Intent
import android.app.Activity
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.History
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material3.*
import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes
import ru.landilf.memeorganizer.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import ru.landilf.memeorganizer.presentation.theme.MemeOrganizerTheme
import ru.landilf.memeorganizer.presentation.theme.ThemeTransition
import ru.landilf.memeorganizer.presentation.theme.rememberThemeTransitionState
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import java.io.File
import ru.landilf.memeorganizer.presentation.common.MediaThumbnail
import ru.landilf.memeorganizer.presentation.common.MediaIndexingBadge
import ru.landilf.memeorganizer.presentation.common.ConfirmationDialog
import ru.landilf.memeorganizer.presentation.common.OperationDialog
import ru.landilf.memeorganizer.presentation.common.SelectionAction
import ru.landilf.memeorganizer.presentation.common.AnimatedDropdownMenu
import ru.landilf.memeorganizer.presentation.common.FloatingMenuItemSurface
import ru.landilf.memeorganizer.presentation.common.StaggeredMenuItem
import ru.landilf.memeorganizer.presentation.common.EmptyState
import ru.landilf.memeorganizer.presentation.common.CancelSelectionButton
import ru.landilf.memeorganizer.presentation.common.DROPDOWN_MENU_ANIMATION_DURATION_MILLIS
import ru.landilf.memeorganizer.presentation.importing.ImportSummary
import ru.landilf.memeorganizer.presentation.importing.asText
import ru.landilf.memeorganizer.presentation.importing.ImportScreen
import ru.landilf.memeorganizer.presentation.importing.ImportSourceMenu
import ru.landilf.memeorganizer.presentation.importing.ImportViewModel
import ru.landilf.memeorganizer.presentation.library.LibraryViewModel
import ru.landilf.memeorganizer.presentation.library.LibraryViewer
import ru.landilf.memeorganizer.presentation.settings.ModelSettingsViewModel
import ru.landilf.memeorganizer.presentation.settings.ModelStatus
import ru.landilf.memeorganizer.presentation.settings.ModelUpdateDialog
import ru.landilf.memeorganizer.presentation.settings.AppUpdateDialog
import ru.landilf.memeorganizer.presentation.settings.AppUpdateNotice
import ru.landilf.memeorganizer.presentation.settings.AppUpdateViewModel
import ru.landilf.memeorganizer.presentation.settings.ModelUpdateNotice
import ru.landilf.memeorganizer.presentation.settings.ModelUpdateViewModel
import ru.landilf.memeorganizer.presentation.settings.DeveloperScreen
import ru.landilf.memeorganizer.presentation.settings.DeveloperViewModel
import ru.landilf.memeorganizer.presentation.settings.AppSettingsViewModel
import ru.landilf.memeorganizer.presentation.settings.ThemeSettingsSection
import ru.landilf.memeorganizer.presentation.settings.SettingsSectionTitle
import ru.landilf.memeorganizer.presentation.settings.SettingsButtonLabel
import ru.landilf.memeorganizer.presentation.settings.SettingsSubsectionTitle
import ru.landilf.memeorganizer.presentation.settings.SettingsDescription
import ru.landilf.memeorganizer.presentation.settings.SettingsRadioGroup
import ru.landilf.memeorganizer.presentation.theme.AppSpacing
import ru.landilf.memeorganizer.presentation.settings.LibraryBackupSection
import ru.landilf.memeorganizer.presentation.settings.LibraryBackupViewModel
import ru.landilf.memeorganizer.presentation.settings.AutomaticBackupSection
import ru.landilf.memeorganizer.presentation.settings.AutomaticBackupViewModel
import ru.landilf.memeorganizer.presentation.search.SearchScreen
import ru.landilf.memeorganizer.presentation.search.SearchViewModel
import ru.landilf.memeorganizer.domain.model.album.Album
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.model.meme.MemeMediaType
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingStatus
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingProgress
import ru.landilf.memeorganizer.presentation.library.AlbumNameError
import ru.landilf.memeorganizer.presentation.library.AlbumNameDialog
import ru.landilf.memeorganizer.presentation.library.AlbumPickerDialog
import ru.landilf.memeorganizer.presentation.library.DeleteMemesConfirmationDialog
import ru.landilf.memeorganizer.presentation.album.AlbumContentsScreen
import ru.landilf.memeorganizer.presentation.indexing.IndexingHistoryScreen
import ru.landilf.memeorganizer.presentation.indexing.ManualIndexingRequest
import ru.landilf.memeorganizer.presentation.indexing.createManualIndexingRequest
import ru.landilf.memeorganizer.domain.model.settings.AppSettings
import ru.landilf.memeorganizer.domain.model.settings.LibrarySort
import ru.landilf.memeorganizer.domain.model.settings.SortDirection
import ru.landilf.memeorganizer.domain.model.settings.ThemeMode
import ru.landilf.memeorganizer.domain.model.settings.UpdateCheckPeriod

private enum class MainTab(val title: Int, val icon: ImageVector, val message: Int) {
    Albums(R.string.navigation_albums, Icons.Default.Collections, R.string.albums_empty),
    Home(R.string.navigation_home, Icons.Default.Home, R.string.library_empty),
    Favorites(R.string.navigation_favorites, Icons.Default.Favorite, R.string.favorites_empty)
}

private enum class SettingsTab(@StringRes val title: Int) {
    General(R.string.settings_tab_general),
    Updates(R.string.settings_tab_updates),
    Backup(R.string.settings_tab_backup),
    Other(R.string.settings_tab_other)
}

private enum class SystemAlbum(@StringRes val title: Int) {
    RecentlyAdded(R.string.albums_recently_added),
    RecentlyUsed(R.string.albums_recently_used)
}

private const val SEARCH_CANDIDATE_IDS_KEY = "search_candidate_ids"
private const val RECENT_ALBUM_PERIOD_MILLIS = 30L * 24 * 60 * 60 * 1_000

private fun List<Meme>.sortedByPreference(
    sort: LibrarySort,
    direction: SortDirection
): List<Meme> {
    val defaultOrder = when (sort) {
        LibrarySort.AddedAt -> sortedWith(
            compareByDescending<Meme> { it.addedAt }.thenByDescending { it.id }
        )
        LibrarySort.UsageCount -> sortedWith(
            compareByDescending<Meme> { it.usageCount }
                .thenByDescending { it.lastUsedAt }
                .thenByDescending { it.addedAt }
        )
        LibrarySort.MediaType -> sortedWith(
            compareBy<Meme> { it.mediaType.sortOrder }.thenByDescending { it.addedAt }
        )
    }
    return if (direction == SortDirection.Ascending) defaultOrder.reversed() else defaultOrder
}

private val MemeMediaType.sortOrder: Int
    get() = when (this) {
        MemeMediaType.Image -> 0
        MemeMediaType.Gif -> 1
        MemeMediaType.Video -> 2
    }

private val LibrarySort.label: Int
    get() = when (this) {
        LibrarySort.AddedAt -> R.string.library_sort_added_at
        LibrarySort.UsageCount -> R.string.library_sort_usage_count
        LibrarySort.MediaType -> R.string.library_sort_media_type
    }

private fun SortDirection.next(): SortDirection = when (this) {
    SortDirection.Ascending -> SortDirection.Descending
    SortDirection.Descending -> SortDirection.Ascending
}

@Composable
private fun SortDirectionIcon(
    direction: SortDirection
) {
    var previousDirection by remember { mutableStateOf(direction) }
    var targetRotation by remember {
        mutableFloatStateOf(if (direction == SortDirection.Descending) 0f else 180f)
    }
    val rotationDegrees = remember {
        Animatable(if (direction == SortDirection.Descending) 0f else 180f)
    }

    LaunchedEffect(direction) {
        if (direction != previousDirection) {
            previousDirection = direction
            targetRotation += 180f
            rotationDegrees.animateTo(
                targetValue = targetRotation,
                animationSpec = tween(DROPDOWN_MENU_ANIMATION_DURATION_MILLIS)
            )
        }
    }

    Icon(
        imageVector = Icons.Default.ArrowDownward,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.graphicsLayer { rotationZ = rotationDegrees.value }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun AppRoot(
    sharedMediaSources: Flow<List<String>> = kotlinx.coroutines.flow.emptyFlow(),
    onFirstFrameReady: () -> Unit = {}
) {
    val navController = rememberNavController()
    val rootSettingsViewModel: AppSettingsViewModel = hiltViewModel()
    val rootSettings = rootSettingsViewModel.loadedSettings.collectAsStateWithLifecycle().value ?: return
    val systemDarkTheme = isSystemInDarkTheme()
    val darkTheme = when (rootSettings.themeMode) {
        ThemeMode.System -> systemDarkTheme
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val view = LocalView.current
    val themeTransition = rememberThemeTransitionState()
    fun changeTheme(mode: ThemeMode) {
        val targetDark = when (mode) {
            ThemeMode.System -> systemDarkTheme
            ThemeMode.Light -> false
            ThemeMode.Dark -> true
        }
        themeTransition.change(darkTheme, targetDark) { rootSettingsViewModel.setThemeMode(mode) }
    }
    SideEffect {
        (view.context as? Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
        onFirstFrameReady()
    }
    val importViewModel: ImportViewModel = hiltViewModel()
    val importState by importViewModel.state.collectAsStateWithLifecycle()
    val modelUpdateViewModel: ModelUpdateViewModel = hiltViewModel()
    val modelUpdateState by modelUpdateViewModel.state.collectAsStateWithLifecycle()
    val appUpdateViewModel: AppUpdateViewModel = hiltViewModel()
    val appUpdateState by appUpdateViewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(sharedMediaSources) {
        sharedMediaSources.collect { sources ->
            if (sources.isEmpty()) return@collect
            importViewModel.setSources(sources)
            navController.navigate("import") { launchSingleTop = true }
        }
    }
    MemeOrganizerTheme(darkTheme = darkTheme) {
        if (appUpdateState.downloadProgress != null || appUpdateState.downloadedApk != null ||
            appUpdateState.failureVisible ||
            (!modelUpdateState.checking && modelUpdateState.available == null && modelUpdateState.progress == null)
        ) {
            AppUpdateDialog(appUpdateState, appUpdateViewModel)
        } else {
            ModelUpdateDialog(
                modelUpdateState,
                modelUpdateViewModel::install,
                modelUpdateViewModel::postpone,
                modelUpdateViewModel::cancelDownload
            )
        }
        ThemeTransition(themeTransition, darkTheme) {
        NavHost(navController = navController, startDestination = "library") {
            composable("library") {
                val libraryViewModel: LibraryViewModel = hiltViewModel()
                val appSettingsViewModel: AppSettingsViewModel = hiltViewModel()
                val loadedMemes by libraryViewModel.memes.collectAsStateWithLifecycle()
                val loadedAlbums by libraryViewModel.albums.collectAsStateWithLifecycle()
                val indexingStatuses by libraryViewModel.indexingStatuses.collectAsStateWithLifecycle()
                val manualIndexingInProgress by libraryViewModel.manualIndexingInProgress
                    .collectAsStateWithLifecycle()
                val indexingProgress by libraryViewModel.indexingProgress.collectAsStateWithLifecycle()
                MainTabsScreen(
                    onSettingsClick = { navController.navigate("settings") },
                    onSearchClick = { navController.navigate("search") },
                    onIndexingHistoryClick = { navController.navigate("indexingHistory") },
                    onOpenModelSettings = { navController.navigate("settings?tab=updates") },
                    onFilesSelected = { sources ->
                        importViewModel.setSources(sources); navController.navigate(
                        "import"
                    )
                    },
                    memes = loadedMemes.orEmpty(),
                    albums = loadedAlbums.orEmpty(),
                    memesLoading = loadedMemes == null,
                    albumsLoading = loadedAlbums == null,
                    indexingStatuses = indexingStatuses,
                    manualIndexingInProgress = manualIndexingInProgress,
                    indexingProgress = indexingProgress,
                    appSettings = rootSettings,
                    libraryViewModel = libraryViewModel,
                    onLibrarySortSelected = appSettingsViewModel::setLibrarySort,
                    onLibrarySortDirectionSelected = appSettingsViewModel::setLibrarySortDirection,
                    summary = importState.summary,
                    onSummaryShown = importViewModel::clearSummary
                )
            }
            composable("indexingHistory") {
                val libraryViewModel: LibraryViewModel = hiltViewModel()
                val runs by libraryViewModel.indexingRuns.collectAsStateWithLifecycle()
                val progress by libraryViewModel.indexingProgress.collectAsStateWithLifecycle()
                val queuePaused by libraryViewModel.indexingQueuePaused.collectAsStateWithLifecycle()
                val clearError by libraryViewModel.indexingHistoryClearError.collectAsStateWithLifecycle()
                val modelAvailable by libraryViewModel.modelAvailable.collectAsStateWithLifecycle()
                val activeStages by libraryViewModel.indexingStages.collectAsStateWithLifecycle()
                IndexingHistoryScreen(
                    progress = progress,
                    runs = runs.orEmpty(),
                    loading = runs == null,
                    activeStages = activeStages.values.toList(),
                    queuePaused = queuePaused,
                    waitingForModel = modelAvailable == false && progress != null,
                    onOpenModelSettings = { navController.navigate("settings?tab=updates") },
                    onPauseQueue = libraryViewModel::pauseIndexingQueue,
                    onResumeQueue = libraryViewModel::resumeIndexingQueue,
                    onCancelQueue = libraryViewModel::cancelIndexingQueue,
                    clearError = clearError,
                    onClearHistory = libraryViewModel::clearIndexingHistory,
                    onDismissClearError = libraryViewModel::dismissIndexingHistoryClearError,
                    onBack = { navController.popBackStack() }
                )
            }
            composable("search") {
                val searchViewModel: SearchViewModel = hiltViewModel()
                val searchState by searchViewModel.state.collectAsStateWithLifecycle()
                SearchScreen(
                    state = searchState,
                    onQueryChanged = searchViewModel::updateQuery,
                    onBack = {
                        searchViewModel.abandonCurrentSearch()
                        navController.popBackStack()
                    },
                    onMemeClick = { result ->
                        searchViewModel.open(result)
                        navController.currentBackStackEntry
                            ?.savedStateHandle
                            ?.set(
                                SEARCH_CANDIDATE_IDS_KEY,
                                ArrayList(searchState.results.map { it.meme.id })
                            )
                        navController.navigate(
                            "viewer/${result.meme.id}?searchId=${result.searchId}" +
                                "&rank=${result.rank}&impressionAtMs=${result.impressionAtMs}"
                        )
                    }
                )
            }
            composable(
                route = "viewer/{memeId}?searchId={searchId}&rank={rank}&impressionAtMs={impressionAtMs}",
                arguments = listOf(
                    navArgument("searchId") {
                        type = NavType.StringType; nullable = true; defaultValue = null
                    },
                    navArgument("rank") { type = NavType.IntType; defaultValue = -1 },
                    navArgument("impressionAtMs") { type = NavType.LongType; defaultValue = -1L }
                )
            ) { entry ->
                val libraryViewModel: LibraryViewModel = hiltViewModel()
                val loadedMemes by libraryViewModel.memes.collectAsStateWithLifecycle()
                val loadedAlbums by libraryViewModel.albums.collectAsStateWithLifecycle()
                val memes = loadedMemes.orEmpty()
                val albums = loadedAlbums.orEmpty()
                val memeId = entry.arguments?.getString("memeId")?.toLongOrNull()
                val searchId = entry.arguments?.getString("searchId")
                val rank = entry.arguments?.getInt("rank") ?: -1
                val impressionAtMs = entry.arguments?.getLong("impressionAtMs") ?: -1L
                val searchCandidateIds = remember(entry) {
                    navController.previousBackStackEntry
                        ?.savedStateHandle
                        ?.get<ArrayList<Long>>(SEARCH_CANDIDATE_IDS_KEY)
                        ?.toList()
                }
                val memesById = memes.associateBy(Meme::id)
                val candidateMemes = searchCandidateIds?.mapNotNull { candidateId ->
                    memesById[candidateId]
                }
                val searchRankByMemeId = searchCandidateIds
                    ?.mapIndexed { index, candidateId -> candidateId to index + 1 }
                    ?.toMap()
                if (memeId != null) LibraryViewer(
                    memes = if (searchId != null) candidateMemes.orEmpty() else memes,
                    albums = albums,
                    initialId = memeId,
                    viewModel = libraryViewModel,
                    onBack = { navController.popBackStack() },
                    onCopy = { meme ->
                        val actionRank = searchRankByMemeId?.get(meme.id) ?: rank
                        if (searchId != null && actionRank > 0 && impressionAtMs > 0) {
                            libraryViewModel.recordSearchCopy(
                                searchId,
                                meme,
                                actionRank,
                                impressionAtMs
                            )
                        }
                    },
                    onShare = { meme ->
                        val actionRank = searchRankByMemeId?.get(meme.id) ?: rank
                        if (searchId != null && actionRank > 0 && impressionAtMs > 0) {
                            libraryViewModel.recordSearchShare(
                                searchId,
                                meme,
                                actionRank,
                                impressionAtMs
                            )
                        }
                    },
                    onFavorite = { meme, isFavorite ->
                        val actionRank = searchRankByMemeId?.get(meme.id) ?: rank
                        if (isFavorite && searchId != null && actionRank > 0 && impressionAtMs > 0) {
                            libraryViewModel.recordSearchFavorite(
                                searchId,
                                meme,
                                actionRank,
                                impressionAtMs
                            )
                        }
                    }
                )
            }
            composable(
                route = "settings?tab={tab}",
                arguments = listOf(navArgument("tab") { type = NavType.StringType; nullable = true; defaultValue = null })
            ) { entry ->
                val modelViewModel: ModelSettingsViewModel = hiltViewModel()
                val appSettingsViewModel: AppSettingsViewModel = hiltViewModel()
                val libraryBackupViewModel: LibraryBackupViewModel = hiltViewModel()
                val automaticBackupViewModel: AutomaticBackupViewModel = hiltViewModel()
                val modelStatus by modelViewModel.status.collectAsStateWithLifecycle()
                val appSettings by appSettingsViewModel.settings.collectAsStateWithLifecycle()
                val modelPicker =
                    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                        if (uri != null) modelViewModel.install(uri)
                    }
                val settingsTabs = SettingsTab.entries
                val settingsPager = rememberPagerState(
                    initialPage = if (entry.arguments?.getString("tab") == "updates") SettingsTab.Updates.ordinal else 0,
                    pageCount = { settingsTabs.size }
                )
                val settingsScope = rememberCoroutineScope()
                var manualUpdateCheck by rememberSaveable { mutableStateOf<String?>(null) }
                val checkInProgress = when (manualUpdateCheck) {
                    "app" -> appUpdateState.checking
                    "model" -> modelUpdateState.checking
                    else -> false
                }
                val checkNotice = when (manualUpdateCheck) {
                    "app" -> when (appUpdateState.notice) {
                        AppUpdateNotice.None -> null
                        AppUpdateNotice.UpToDate -> R.string.settings_app_update_up_to_date
                        AppUpdateNotice.Offline -> R.string.settings_model_update_offline
                        AppUpdateNotice.RateLimited -> R.string.settings_update_rate_limited
                        AppUpdateNotice.Incompatible -> R.string.settings_app_update_incompatible
                        AppUpdateNotice.PermissionDenied -> R.string.settings_app_update_permission_denied
                        AppUpdateNotice.Error -> R.string.settings_app_update_error
                    }
                    "model" -> when (modelUpdateState.notice) {
                        ModelUpdateNotice.None -> null
                        ModelUpdateNotice.UpToDate -> R.string.settings_model_update_up_to_date
                        ModelUpdateNotice.Offline -> R.string.settings_model_update_offline
                        ModelUpdateNotice.RateLimited -> R.string.settings_update_rate_limited
                        ModelUpdateNotice.Installed -> R.string.settings_model_update_installed
                        ModelUpdateNotice.InsufficientStorage -> R.string.settings_model_storage_error
                        ModelUpdateNotice.Incompatible -> R.string.settings_model_incompatible
                        ModelUpdateNotice.Error -> R.string.settings_model_update_error
                    }
                    else -> null
                }
                LaunchedEffect(manualUpdateCheck, appUpdateState.available, modelUpdateState.available) {
                    if ((manualUpdateCheck == "app" && appUpdateState.available != null) ||
                        (manualUpdateCheck == "model" && modelUpdateState.available != null)
                    ) manualUpdateCheck = null
                }
                if (manualUpdateCheck != null && (checkInProgress || checkNotice != null) &&
                    !(manualUpdateCheck == "app" && appUpdateState.available != null) &&
                    !(manualUpdateCheck == "model" && modelUpdateState.available != null)
                ) {
                    OperationDialog(
                        title = stringResource(if (manualUpdateCheck == "app") R.string.settings_app_updates else R.string.settings_model_package),
                        busy = checkInProgress,
                        onCancel = {
                            if (manualUpdateCheck == "app") appUpdateViewModel.cancelCheck()
                            else modelUpdateViewModel.cancelCheck()
                            manualUpdateCheck = null
                        },
                        onDismiss = { manualUpdateCheck = null }
                    ) {
                        if (checkInProgress) {
                            Column {
                                Text(stringResource(R.string.settings_model_update_checking))
                                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = AppSpacing.section))
                            }
                        } else checkNotice?.let { Text(stringResource(it)) }
                    }
                }
                Scaffold(topBar = {
                    Column {
                        TopAppBar(title = {}, navigationIcon = {
                            IconButton(onClick = { navController.popBackStack() }) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.back_button)
                                )
                            }
                        })
                        ScrollableTabRow(
                            selectedTabIndex = settingsPager.currentPage,
                            edgePadding = 0.dp
                        ) {
                            settingsTabs.forEachIndexed { index, tab ->
                                Tab(
                                    selected = settingsPager.currentPage == index,
                                    onClick = {
                                        settingsScope.launch { settingsPager.animateScrollToPage(index) }
                                    },
                                    text = { Text(stringResource(tab.title)) }
                                )
                            }
                        }
                    }
                }) { padding ->
                    HorizontalPager(
                        state = settingsPager,
                        modifier = Modifier.fillMaxSize().padding(padding)
                    ) { page ->
                        Column(
                            modifier = Modifier.fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(AppSpacing.screen)
                        ) {
                            when (settingsTabs[page]) {
                                SettingsTab.General -> {
                                    ThemeSettingsSection(
                                        selected = appSettings.themeMode,
                                        onSelect = ::changeTheme
                                    )
                                    HorizontalDivider(Modifier.padding(vertical = AppSpacing.section))
                                    SettingsSectionTitle(stringResource(R.string.settings_system_albums))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            stringResource(R.string.albums_recently_added),
                                            modifier = Modifier.weight(1f)
                                        )
                                        AppSwitch(
                                            checked = appSettings.showRecentlyAddedAlbum,
                                            onCheckedChange = appSettingsViewModel::setRecentlyAddedAlbumVisible
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            stringResource(R.string.albums_recently_used),
                                            modifier = Modifier.weight(1f)
                                        )
                                        AppSwitch(
                                            checked = appSettings.showRecentlyUsedAlbum,
                                            onCheckedChange = appSettingsViewModel::setRecentlyUsedAlbumVisible
                                        )
                                    }
                                }
                                SettingsTab.Updates -> {
                                    SettingsSectionTitle(stringResource(R.string.settings_app_updates))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            stringResource(R.string.settings_automatic_update_checks),
                                            modifier = Modifier.weight(1f)
                                        )
                                        AppSwitch(
                                            checked = appSettings.automaticUpdateChecksEnabled,
                                            onCheckedChange = appSettingsViewModel::setAutomaticUpdateChecksEnabled
                                        )
                                    }
                                    SettingsDescription(
                                        stringResource(R.string.settings_automatic_update_checks_description),
                                        modifier = Modifier.padding(top = AppSpacing.caption)
                                    )
                                    SettingsSubsectionTitle(
                                        stringResource(R.string.settings_update_check_period),
                                        modifier = Modifier.padding(top = AppSpacing.section)
                                    )
                                    SettingsRadioGroup(
                                        options = UpdateCheckPeriod.entries,
                                        selected = appSettings.updateCheckPeriod,
                                        onSelect = appSettingsViewModel::setUpdateCheckPeriod,
                                        enabled = appSettings.automaticUpdateChecksEnabled,
                                        label = { period ->
                                            stringResource(
                                                when (period) {
                                                    UpdateCheckPeriod.Every3Days -> R.string.settings_automatic_backup_period_3_days
                                                    UpdateCheckPeriod.Weekly -> R.string.settings_automatic_backup_period_week
                                                    UpdateCheckPeriod.Every2Weeks -> R.string.settings_automatic_backup_period_2_weeks
                                                }
                                            )
                                        }
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            manualUpdateCheck = "app"
                                            appUpdateViewModel.checkForUpdates()
                                        },
                                        enabled = !appUpdateState.checking && appUpdateState.downloadProgress == null,
                                        modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.subsection)
                                    ) { SettingsButtonLabel(stringResource(R.string.settings_app_check_update)) }
                                    if (manualUpdateCheck == null && appUpdateState.notice == AppUpdateNotice.PermissionDenied) {
                                        Text(stringResource(R.string.settings_app_update_permission_denied))
                                    }
                                    HorizontalDivider(Modifier.padding(vertical = AppSpacing.section))
                                    SettingsSectionTitle(stringResource(R.string.settings_model_package))
                                    SettingsDescription(
                                        stringResource(
                                            when (modelStatus) {
                                                ModelStatus.Checking -> R.string.settings_model_checking
                                                ModelStatus.NotInstalled -> R.string.settings_model_not_installed
                                                ModelStatus.Installing -> R.string.settings_model_installing
                                                ModelStatus.Installed -> R.string.settings_model_installed
                                                ModelStatus.InsufficientStorage -> R.string.settings_model_storage_error
                                                ModelStatus.Incompatible -> R.string.settings_model_incompatible
                                                ModelStatus.Error -> R.string.settings_model_error
                                            }
                                        ),
                                        modifier = Modifier.padding(top = AppSpacing.caption)
                                    )
                                    if (modelStatus == ModelStatus.Installing || modelStatus == ModelStatus.Checking) {
                                        LinearProgressIndicator(Modifier.fillMaxWidth())
                                    }
                                    Button(
                                        onClick = {
                                            modelPicker.launch(
                                                arrayOf(
                                                    "application/gzip",
                                                    "application/x-gzip",
                                                    "application/octet-stream",
                                                    "application/x-tar",
                                                    "*/*"
                                                )
                                            )
                                        },
                                        enabled = modelStatus != ModelStatus.Installing && modelStatus != ModelStatus.Checking,
                                        modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.subsection)
                                    ) {
                                        SettingsButtonLabel(stringResource(R.string.settings_model_choose))
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            manualUpdateCheck = "model"
                                            modelUpdateViewModel.checkForUpdates()
                                        },
                                        enabled = !modelUpdateState.checking && modelUpdateState.progress == null,
                                        modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.subsection)
                                    ) {
                                        SettingsButtonLabel(stringResource(R.string.settings_model_check_update))
                                    }
                                    if (manualUpdateCheck == null) {
                                        val installNotice = when (modelUpdateState.notice) {
                                            ModelUpdateNotice.Installed -> R.string.settings_model_update_installed
                                            ModelUpdateNotice.InsufficientStorage -> R.string.settings_model_storage_error
                                            ModelUpdateNotice.Incompatible -> R.string.settings_model_incompatible
                                            ModelUpdateNotice.Error -> R.string.settings_model_update_error
                                            else -> null
                                        }
                                        if (installNotice != null) Text(stringResource(installNotice))
                                    }

                                }
                                SettingsTab.Backup -> {
                                    LibraryBackupSection(libraryBackupViewModel)
                                    HorizontalDivider(Modifier.padding(vertical = AppSpacing.section))
                                    AutomaticBackupSection(automaticBackupViewModel)
                                }
                                SettingsTab.Other -> {
                                    if (appSettings.developerModeEnabled) {
                                        OutlinedButton(onClick = { navController.navigate("developer") }, modifier = Modifier.fillMaxWidth()) {
                                            SettingsButtonLabel(stringResource(R.string.settings_developer))
                                        }
                                    }
                                    OutlinedButton(onClick = { navController.navigate("components") }, modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.element)) {
                                        SettingsButtonLabel(stringResource(R.string.settings_theme_components))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            composable("components") {
                ComponentGallery(
                    initialDark = darkTheme,
                    developerModeEnabled = rootSettings.developerModeEnabled,
                    onBack = { navController.popBackStack() },
                    onEnableDeveloperMode = rootSettingsViewModel::enableDeveloperMode
                )
            }
            composable("developer") {
                val developerViewModel: DeveloperViewModel = hiltViewModel()
                DeveloperScreen(
                    viewModel = developerViewModel,
                    onDisableDeveloperMode = {
                        rootSettingsViewModel.disableDeveloperMode()
                        navController.popBackStack()
                    },
                    onBack = { navController.popBackStack() }
                )
            }
            composable("import") {
                ImportScreen(importState, importViewModel, onClose = {
                    if (navController.currentDestination?.route == "import") {
                        navController.popBackStack("library", inclusive = false)
                    }
                })
            }
        }

        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumGridItem(
    name: String,
    cover: Meme?,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    selected: Boolean = false
) {
    val context = LocalContext.current
    Card(
        border = if (selected) androidx.compose.foundation.BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier.fillMaxWidth().combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick
        )
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
            if (cover != null) {
                MediaThumbnail(
                    uri = Uri.fromFile(File(context.filesDir, "memes/${cover.storedFileName}")),
                    mimeType = cover.mimeType,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    Icons.Default.Collections,
                    contentDescription = null,
                    modifier = Modifier.align(Alignment.Center).size(48.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                contentColor = MaterialTheme.colorScheme.onSurface
            ) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun MainTabsScreen(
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
    onSummaryShown: () -> Unit
) {
    val tabs = MainTab.entries
    val pagerState =
        rememberPagerState(initialPage = MainTab.Home.ordinal, pageCount = { tabs.size })
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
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
    val albumContentsGridState = rememberSaveable(
        openedAlbumId, openedSystemAlbum, saver = LazyGridState.Saver
    ) { LazyGridState() }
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

    LaunchedEffect(pagerState.currentPage, selected.isNotEmpty(), openedId, openedAlbumId, openedSystemAlbum) {
        if (tabs[pagerState.currentPage] == MainTab.Albums || selected.isNotEmpty() ||
            openedId != null || openedAlbumId != null || openedSystemAlbum != null
        ) sortMenuExpanded = false
        if (tabs[pagerState.currentPage] != MainTab.Home || selected.isNotEmpty() ||
            openedId != null || openedAlbumId != null || openedSystemAlbum != null
        ) menuExpanded = false
    }
    val albumRenameError by libraryViewModel.albumRenameError.collectAsStateWithLifecycle()
    val albumMemesState by libraryViewModel.albumMemes.collectAsStateWithLifecycle()
    val albumMemes = albumMemesState.memes.takeIf { albumMemesState.albumId == openedAlbumId }.orEmpty()
    val openedAlbum = albums.firstOrNull { it.id == openedAlbumId }
    val sortedMemes = remember(memes, appSettings.librarySort, appSettings.librarySortDirection) {
        memes.sortedByPreference(appSettings.librarySort, appSettings.librarySortDirection)
    }
    val visibleSystemAlbums = SystemAlbum.entries.filter { album ->
        when (album) {
            SystemAlbum.RecentlyAdded -> appSettings.showRecentlyAddedAlbum
            SystemAlbum.RecentlyUsed -> appSettings.showRecentlyUsedAlbum
        }
    }
    val recentStartMillis = System.currentTimeMillis() - RECENT_ALBUM_PERIOD_MILLIS
    val systemAlbumMemes = when (openedSystemAlbum) {
        SystemAlbum.RecentlyAdded -> memes.filter { it.addedAt.toEpochMilli() >= recentStartMillis }
        SystemAlbum.RecentlyUsed -> memes.filter { meme ->
            meme.lastUsedAt?.toEpochMilli()?.let { it >= recentStartMillis } == true
        }.sortedByDescending { it.lastUsedAt }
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
    if (deleteError) AlertDialog(
        onDismissRequest = libraryViewModel::clearDeleteError,
        title = { Text(stringResource(R.string.library_delete_error)) },
        confirmButton = {
            TextButton(onClick = libraryViewModel::clearDeleteError) {
                Text(stringResource(R.string.ok_button))
            }
        })
    indexingFailure?.let { failure ->
        AlertDialog(
            onDismissRequest = libraryViewModel::dismissIndexingFailure,
            title = { Text(stringResource(R.string.indexing_failure_title)) },
            text = {
                Text(stringResource(R.string.indexing_failure_message, failure.reason))
            },
            confirmButton = {
                TextButton(onClick = libraryViewModel::retryIndexingFailure) {
                    Text(stringResource(R.string.indexing_failure_retry))
                }
            },
            dismissButton = {
                TextButton(onClick = libraryViewModel::dismissIndexingFailure) {
                    Text(stringResource(R.string.cancel_button))
                }
            }
        )
    }
    manualIndexingRequest?.let { request ->
        AlertDialog(
            onDismissRequest = { manualIndexingRequest = null },
            title = {
                Text(stringResource(if (request.onlyFailed) {
                    R.string.library_retry_failed_indexing_title
                } else R.string.library_reprocess_all_title))
            },
            text = {
                Text(stringResource(
                    if (request.onlyFailed) R.string.library_retry_failed_indexing_message
                    else R.string.library_reprocess_all_message,
                    request.memeIds.size
                ))
            },
            confirmButton = {
                TextButton(onClick = {
                    manualIndexingRequest = null
                    libraryViewModel.scheduleManualIndexing(
                        memeIds = request.memeIds,
                        onScheduled = { count ->
                            selected = emptySet()
                            selectionResetVersion++
                            Toast.makeText(
                                context,
                                context.getString(R.string.library_indexing_scheduled, count),
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onError = {
                            Toast.makeText(context, R.string.library_indexing_schedule_error, Toast.LENGTH_SHORT).show()
                        }
                    )
                }) { Text(stringResource(R.string.library_reprocess_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { manualIndexingRequest = null }) {
                    Text(stringResource(R.string.cancel_button))
                }
            }
        )
    }
    if (openedId != null) {
        LaunchedEffect(openedId) { snackbar.currentSnackbarData?.dismiss() }
        val viewerMemes = when {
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
            currentAlbumId = if (openedFromAlbum) openedAlbumId else null
        )
        return
    }
    if (albumDialogVisible) {
        val errorText = when (albumCreationError) {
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
            }
        )
    }
    if (albumToRename != null) {
        val errorText = when (albumRenameError) {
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
            }
        )
    }
    if (albumToDelete != null) {
        ConfirmationDialog(
            title = R.string.albums_delete_title,
            message = R.string.albums_delete_message,
            onConfirm = {
                libraryViewModel.deleteAlbum(albumToDelete.id) {
                    if (openedAlbumId == albumToDelete.id) openedAlbumId = null
                    albumDeleteId = null
                }
            },
            onDismiss = { albumDeleteId = null }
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
            processingEnabled = processingEnabled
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
            processingEnabled = processingEnabled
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
            onDismiss = { albumPickerVisible = false }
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
            onDismiss = { confirmDelete = false }
        )
    }
    fun acceptUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        uris.forEach { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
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
    val summaryText = summary?.asText()
    val currentMemes = when (tabs[pagerState.currentPage]) {
        MainTab.Home -> sortedMemes
        MainTab.Favorites -> sortedMemes.filter { it.isFavorite }
        MainTab.Albums -> emptyList()
    }
    LaunchedEffect(summaryText) {
        if (summaryText != null) {
            onSummaryShown()
            scope.launch { snackbar.showSnackbar(summaryText) }
        }
    }

    val modelAvailable by libraryViewModel.modelAvailable.collectAsStateWithLifecycle()
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            CenterAlignedTopAppBar(colors = TopAppBarDefaults.topAppBarColors(
                navigationIconContentColor = MaterialTheme.colorScheme.primary,
                actionIconContentColor = MaterialTheme.colorScheme.primary
            ), title = {
                if (albumWithOptions != null) {
                    Text(albumWithOptions.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } else if (selected.isNotEmpty()) {
                    Text(stringResource(R.string.import_selected_count, selected.size))
                }
            }, navigationIcon = {
                if (selected.isNotEmpty() || albumWithOptions != null) {
                    CancelSelectionButton { selected = emptySet(); albumOptionsId = null }
                }
            }, actions = {
                if (selected.isNotEmpty()) {
                    IconButton(
                        onClick = { requestIndexing(selected, selectedOnly = true) },
                        enabled = processingEnabled
                    ) {
                        Icon(Icons.Default.Refresh, stringResource(R.string.library_reprocess))
                    }
                } else if (albumWithOptions == null) {
                    if (tabs[pagerState.currentPage] != MainTab.Albums) {
                        Box {
                            IconButton(onClick = {
                                sortMenuExpanded = !sortMenuExpanded
                                if (sortMenuExpanded) menuExpanded = false
                            }) {
                                Icon(
                                    Icons.Default.FilterList,
                                    contentDescription = stringResource(R.string.library_sort)
                                )
                            }
                            AnimatedDropdownMenu(
                                expanded = sortMenuExpanded,
                                modifier = Modifier.widthIn(min = 240.dp),
                                showContainer = false,
                                onDismissRequest = { sortMenuExpanded = false }
                            ) {
                                LibrarySort.entries.forEachIndexed { index, sort ->
                                    if (index > 0) Spacer(Modifier.height(8.dp))
                                    StaggeredMenuItem(order = index, itemCount = LibrarySort.entries.size) {
                                        FloatingMenuItemSurface(modifier = Modifier.heightIn(min = 56.dp)) {
                                            DropdownMenuItem(
                                                text = {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Box(Modifier.size(24.dp)) {
                                                            androidx.compose.animation.AnimatedVisibility(
                                                                visible = sort == appSettings.librarySort,
                                                                enter = fadeIn(tween(DROPDOWN_MENU_ANIMATION_DURATION_MILLIS)),
                                                                exit = fadeOut(tween(DROPDOWN_MENU_ANIMATION_DURATION_MILLIS))
                                                            ) {
                                                                Icon(
                                                                    Icons.Default.Check,
                                                                    contentDescription = null,
                                                                    tint = MaterialTheme.colorScheme.primary
                                                                )
                                                            }
                                                        }
                                                        Box(Modifier.size(24.dp)) {
                                                            androidx.compose.animation.AnimatedVisibility(
                                                                visible = sort == appSettings.librarySort,
                                                                enter = fadeIn(tween(DROPDOWN_MENU_ANIMATION_DURATION_MILLIS)),
                                                                exit = fadeOut(tween(DROPDOWN_MENU_ANIMATION_DURATION_MILLIS))
                                                            ) {
                                                                SortDirectionIcon(direction = appSettings.librarySortDirection)
                                                            }
                                                        }
                                                        Text(
                                                            text = stringResource(sort.label),
                                                            modifier = Modifier.weight(1f).basicMarquee(iterations = Int.MAX_VALUE),
                                                            style = MaterialTheme.typography.titleSmall,
                                                            maxLines = 1,
                                                            softWrap = false
                                                        )
                                                    }
                                                },
                                                onClick = {
                                                    if (sort == appSettings.librarySort) {
                                                        onLibrarySortDirectionSelected(
                                                            appSettings.librarySortDirection.next()
                                                        )
                                                    } else {
                                                        onLibrarySortSelected(sort)
                                                    }
                                                },
                                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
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
                            contentDescription = stringResource(R.string.indexing_history_open)
                        )
                    }
                    Box(contentAlignment = Alignment.Center) {
                        IconButton(
                            onClick = { requestIndexing(currentMemes.map(Meme::id)) },
                            enabled = currentMemes.isNotEmpty() && processingEnabled
                        ) {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = stringResource(R.string.library_reprocess)
                            )
                        }
                        indexingProgress?.let { progress ->
                            CircularProgressIndicator(
                                progress = { progress.fraction },
                                modifier = Modifier.size(32.dp),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.inversePrimary,
                                strokeWidth = 2.dp
                            )
                        }
                    }
                    IconButton(onClick = onSearchClick) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = stringResource(R.string.search_open)
                        )
                    }
                    IconButton(onClick = onSettingsClick) {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = stringResource(R.string.settings_open)
                        )
                    }
                }
            })
        },
        bottomBar = {
            if (albumWithOptions != null) NavigationBar {
                SelectionAction(stringResource(R.string.albums_rename), Icons.Default.Edit, onClick = {
                    renamedAlbumName = albumWithOptions.name
                    libraryViewModel.clearAlbumRenameError()
                    albumRenameId = albumWithOptions.id
                    albumOptionsId = null
                })
                SelectionAction(stringResource(R.string.albums_delete), Icons.Default.Delete, onClick = {
                    albumDeleteId = albumWithOptions.id
                    albumOptionsId = null
                })
            } else if (selected.isNotEmpty()) NavigationBar {
                SelectionAction(stringResource(R.string.import_select_all), Icons.Default.SelectAll, onClick = {
                    selected = currentMemes.map { it.id }.toSet()
                })
                SelectionAction(
                    stringResource(R.string.albums_add_memes), Icons.Default.Collections,
                    onClick = { albumPickerVisible = true }, enabled = albums.isNotEmpty()
                )
                SelectionAction(stringResource(R.string.import_delete), Icons.Default.Delete, onClick = {
                    confirmDelete = true
                })
            } else NavigationBar {
                tabs.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = pagerState.currentPage == index,
                        onClick = { scope.launch { pagerState.animateScrollToPage(index) } },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(stringResource(tab.title)) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primary,
                            unselectedIconColor = MaterialTheme.colorScheme.primary,
                            unselectedTextColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }
            }
        },
        floatingActionButton = {
            if (tabs[pagerState.currentPage] == MainTab.Albums && selected.isEmpty() && albumWithOptions == null) {
                FloatingActionButton(onClick = {
                    albumName = ""
                    libraryViewModel.clearAlbumCreationError()
                    albumDialogVisible = true
                }) { Icon(Icons.Default.CreateNewFolder, stringResource(R.string.albums_create)) }
            } else if (tabs[pagerState.currentPage] == MainTab.Home && selected.isEmpty()) {
                val addIconRotation by animateFloatAsState(
                    targetValue = if (menuExpanded) 45f else 0f,
                    animationSpec = tween(DROPDOWN_MENU_ANIMATION_DURATION_MILLIS),
                    label = "importMenuIconRotation"
                )
                Box {
                    FloatingActionButton(onClick = {
                        menuExpanded = !menuExpanded
                        if (menuExpanded) sortMenuExpanded = false
                    }) {
                        Icon(
                            Icons.Default.Add,
                            stringResource(if (menuExpanded) R.string.library_import_close_menu else R.string.library_add),
                            modifier = Modifier.graphicsLayer { rotationZ = addIconRotation }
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
                        }
                    )
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
        if (modelAvailable == false && indexingProgress != null) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(horizontal = AppSpacing.section, vertical = AppSpacing.element)) {
                    Text(
                        text = stringResource(R.string.indexing_waiting_for_model),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = onOpenModelSettings,
                        modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.element)
                    ) {
                        Text(stringResource(R.string.indexing_open_model_settings))
                    }
                }
            }
        }
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = selected.isEmpty() && albumWithOptions == null,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val pageMemes = when (tabs[page]) {
                MainTab.Home -> sortedMemes
                MainTab.Favorites -> sortedMemes.filter { it.isFavorite }
                MainTab.Albums -> emptyList()
            }
            val pageLoading = memesLoading || (tabs[page] == MainTab.Albums && albumsLoading)
            if (pageLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (tabs[page] == MainTab.Albums && visibleSystemAlbums.isEmpty() && albums.isEmpty()) {
                EmptyState(
                    message = stringResource(R.string.albums_empty),
                    style = MaterialTheme.typography.titleLarge
                )
            } else if (tabs[page] == MainTab.Albums) {
                val memesById = remember(memes) { memes.associateBy(Meme::id) }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    state = albumsGridState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(visibleSystemAlbums, key = { "system_${it.name}" }) { album ->
                        val cover = when (album) {
                            SystemAlbum.RecentlyAdded -> memes
                                .filter { it.addedAt.toEpochMilli() >= recentStartMillis }
                                .maxByOrNull { it.addedAt }
                            SystemAlbum.RecentlyUsed -> memes
                                .filter { (it.lastUsedAt?.toEpochMilli() ?: 0L) >= recentStartMillis }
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
                            }
                        )
                    }
                    items(albums, key = { "album_${it.id}" }) { album ->
                        AlbumGridItem(
                            name = album.name,
                            cover = album.coverMemeId?.let(memesById::get),
                            onClick = {
                                if (albumWithOptions != null) albumOptionsId = if (albumOptionsId == album.id) null else album.id
                                else openedAlbumId = album.id
                            },
                            onLongClick = { albumOptionsId = album.id },
                            selected = albumOptionsId == album.id
                        )
                    }
                }
            } else if (pageMemes.isNotEmpty()) {
                LazyVerticalGrid(
                    modifier = Modifier.fillMaxSize(),
                    state = if (tabs[page] == MainTab.Home) homeGridState else favoritesGridState,
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(
                        items = pageMemes,
                        key = { it.id },
                        contentType = { meme ->
                            if (meme.mimeType.startsWith("video/")) "video" else "image"
                        }
                    ) { meme ->
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(1f).combinedClickable(
                                onLongClick = { selected = selected + meme.id },
                                onClick = {
                                    if (selected.isEmpty()) {
                                        openedFromFavorites = tabs[page] == MainTab.Favorites
                                        openedFromAlbum = false
                                        openedId = meme.id
                                    } else selected =
                                        if (meme.id in selected) selected - meme.id else selected + meme.id
                                })
                        ) {
                            MediaThumbnail(
                                Uri.fromFile(
                                    File(
                                        context.filesDir,
                                        "memes/${meme.storedFileName}"
                                    )
                                ), meme.mimeType, Modifier.fillMaxSize()
                            )
                            MediaIndexingBadge(
                                status = indexingStatuses[meme.id],
                                modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp),
                                onClick = if (
                                    indexingStatuses[meme.id] == MediaIndexingStatus.Failed
                                ) {
                                    { libraryViewModel.openIndexingFailure(meme.id) }
                                } else {
                                    null
                                }
                            )
                            if (meme.id in selected) Checkbox(
                                true,
                                { selected = selected - meme.id },
                                modifier = Modifier.align(Alignment.TopEnd)
                            )
                        }
                    }
                }
            } else {
                EmptyState(
                    message = stringResource(tabs[page].message),
                    style = MaterialTheme.typography.titleLarge,
                    supportingText = if (tabs[page] == MainTab.Home) {
                        stringResource(R.string.library_add_hint)
                    } else null,
                    supportingStyle = MaterialTheme.typography.bodyMedium
                )
            }
        }
        }
    }
}

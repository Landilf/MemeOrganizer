package ru.landilf.memeorganizer.presentation

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.flow.Flow
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.model.settings.ThemeMode
import ru.landilf.memeorganizer.presentation.common.LocalAlternativeDropdownMenus
import ru.landilf.memeorganizer.presentation.importing.ImportScreen
import ru.landilf.memeorganizer.presentation.importing.ImportViewModel
import ru.landilf.memeorganizer.presentation.indexing.IndexingHistoryScreen
import ru.landilf.memeorganizer.presentation.library.LibraryViewModel
import ru.landilf.memeorganizer.presentation.library.LibraryViewer
import ru.landilf.memeorganizer.presentation.media.BrowserMode
import ru.landilf.memeorganizer.presentation.media.MediaBrowser
import ru.landilf.memeorganizer.presentation.search.SearchHistoryViewModel
import ru.landilf.memeorganizer.presentation.search.SearchScreen
import ru.landilf.memeorganizer.presentation.search.SearchViewModel
import ru.landilf.memeorganizer.presentation.settings.AppSettingsViewModel
import ru.landilf.memeorganizer.presentation.settings.AppUpdateDialog
import ru.landilf.memeorganizer.presentation.settings.AppUpdateViewModel
import ru.landilf.memeorganizer.presentation.settings.DeveloperScreen
import ru.landilf.memeorganizer.presentation.settings.DeveloperViewModel
import ru.landilf.memeorganizer.presentation.settings.ModelUpdateDialog
import ru.landilf.memeorganizer.presentation.settings.ModelUpdateViewModel
import ru.landilf.memeorganizer.presentation.settings.SettingsScreen
import ru.landilf.memeorganizer.presentation.theme.MemeOrganizerTheme
import ru.landilf.memeorganizer.presentation.theme.ThemeTransition
import ru.landilf.memeorganizer.presentation.theme.rememberThemeTransitionState

private const val SEARCH_CANDIDATE_IDS_KEY = "search_candidate_ids"
private const val REMOVED_IDS_KEY = "removed_result_ids"

@Composable
fun AppRoot(
    sharedMediaSources: Flow<List<String>> = kotlinx.coroutines.flow.emptyFlow(),
    openOperationHistory: Flow<Unit> = kotlinx.coroutines.flow.emptyFlow(),
    onFirstFrameReady: () -> Unit = {},
) {
    val navController = rememberNavController()
    fun backFrom(entry: NavBackStackEntry): Boolean {
        return !(navController.currentBackStackEntry !== entry ||
            navController.previousBackStackEntry == null) && navController.popBackStack()
    }
    val rootSettingsViewModel: AppSettingsViewModel = hiltViewModel()
    val rootSettings =
        rootSettingsViewModel.loadedSettings.collectAsStateWithLifecycle().value ?: return
    val systemDarkTheme = isSystemInDarkTheme()
    val darkTheme =
        when (rootSettings.themeMode) {
            ThemeMode.System -> systemDarkTheme
            ThemeMode.Light -> false
            ThemeMode.Dark -> true
        }
    val view = LocalView.current
    val themeTransition = rememberThemeTransitionState()
    fun changeTheme(mode: ThemeMode) {
        val targetDark =
            when (mode) {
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
            importViewModel.setSources(importViewModel.state.value.sources + sources)
            navController.navigate("import") { launchSingleTop = true }
        }
    }
    LaunchedEffect(openOperationHistory) {
        openOperationHistory.collect {
            navController.navigate("indexingHistory") { launchSingleTop = true }
        }
    }
    MemeOrganizerTheme(darkTheme = darkTheme) {
        if (
            rootSettings.offerBackupSetup &&
                !importState.importing &&
                importState.sources.isEmpty() &&
                importState.summary == null &&
                navController.currentBackStackEntryAsState().value?.destination?.route == "library"
        ) {
            ru.landilf.memeorganizer.presentation.settings.FirstBackupSetup()
        } else if (
            appUpdateState.downloadProgress != null ||
                appUpdateState.downloadedApk != null ||
                appUpdateState.failureVisible ||
                (!modelUpdateState.checking &&
                    modelUpdateState.available == null &&
                    modelUpdateState.progress == null &&
                    !modelUpdateState.resultVisible)
        ) {
            AppUpdateDialog(appUpdateState, appUpdateViewModel)
        } else {
            ModelUpdateDialog(
                modelUpdateState,
                modelUpdateViewModel::install,
                modelUpdateViewModel::postpone,
                modelUpdateViewModel::cancelDownload,
                modelUpdateViewModel::dismissResult,
            )
        }
        CompositionLocalProvider(
            LocalAlternativeDropdownMenus provides rootSettings.alternativeDropdownMenus,
            ru.landilf.memeorganizer.presentation.library.LocalUseTrash provides
                rootSettings.useTrash,
        ) {
            ThemeTransition(themeTransition, darkTheme) {
                NavHost(navController = navController, startDestination = "library") {
                    composable("library") {
                        val libraryViewModel: LibraryViewModel = hiltViewModel()
                        LibraryActionErrors(libraryViewModel)
                        val appSettingsViewModel: AppSettingsViewModel = hiltViewModel()
                        val loadedMemes by libraryViewModel.memes.collectAsStateWithLifecycle()
                        val loadedAlbums by libraryViewModel.albums.collectAsStateWithLifecycle()
                        val indexingStatuses by
                            libraryViewModel.indexingStatuses.collectAsStateWithLifecycle()
                        val manualIndexingInProgress by
                            libraryViewModel.manualIndexingInProgress.collectAsStateWithLifecycle()
                        val indexingProgress by
                            libraryViewModel.indexingProgress.collectAsStateWithLifecycle()
                        MainTabsScreen(
                            onSettingsClick = { navController.navigate("settings") },
                            onSearchClick = { navController.navigate("search") },
                            onIndexingHistoryClick = { navController.navigate("indexingHistory") },
                            onOpenModelSettings = {
                                navController.navigate("settings?tab=updates")
                            },
                            onGallery = { navController.navigate("gallery") },
                            onFilesSelected = { sources ->
                                importViewModel.setSources(sources, explicitPick = true)
                                navController.navigate("import")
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
                            onLibrarySortDirectionSelected =
                                appSettingsViewModel::setLibrarySortDirection,
                            summary =
                                importState.summary.takeIf {
                                    importState.sources.isEmpty() && !importState.importing
                                },
                            onSummaryShown = importViewModel::clearSummary,
                        )
                    }
                    composable("indexingHistory") { entry ->
                        val libraryViewModel: LibraryViewModel = hiltViewModel()
                        val runs by libraryViewModel.indexingRuns.collectAsStateWithLifecycle()
                        val updateRuns by libraryViewModel.updateRuns.collectAsStateWithLifecycle()
                        val progress by
                            libraryViewModel.indexingProgress.collectAsStateWithLifecycle()
                        val queuePaused by
                            libraryViewModel.indexingQueuePaused.collectAsStateWithLifecycle()
                        val clearError by
                            libraryViewModel.indexingHistoryClearError.collectAsStateWithLifecycle()
                        val modelAvailable by
                            libraryViewModel.modelAvailable.collectAsStateWithLifecycle()
                        val activeStages by
                            libraryViewModel.indexingStages.collectAsStateWithLifecycle()
                        val estimateData by
                            libraryViewModel.indexingEstimateData.collectAsStateWithLifecycle()
                        IndexingHistoryScreen(
                            progress = progress,
                            runs = runs.orEmpty(),
                            updateRuns = updateRuns,
                            loading = runs == null,
                            activeStages = activeStages.values.toList(),
                            estimateData = estimateData,
                            queuePaused = queuePaused,
                            waitingForModel = modelAvailable == false && progress != null,
                            onOpenModelSettings = {
                                navController.navigate("settings?tab=updates")
                            },
                            onPauseQueue = libraryViewModel::pauseIndexingQueue,
                            onResumeQueue = libraryViewModel::resumeIndexingQueue,
                            onCancelQueue = libraryViewModel::cancelIndexingQueue,
                            clearError = clearError,
                            onClearHistory = libraryViewModel::clearIndexingHistory,
                            onDismissClearError =
                                libraryViewModel::dismissIndexingHistoryClearError,
                            onBack = { backFrom(entry) },
                        )
                    }
                    composable("search") { entry ->
                        val searchViewModel: SearchViewModel = hiltViewModel()
                        LaunchedEffect(entry) {
                            entry.savedStateHandle
                                .getStateFlow(REMOVED_IDS_KEY, arrayListOf<Long>())
                                .collect { removed ->
                                    if (removed.isNotEmpty()) {
                                        searchViewModel.removeResults(removed.toSet())
                                        entry.savedStateHandle[REMOVED_IDS_KEY] =
                                            arrayListOf<Long>()
                                    }
                                }
                        }
                        LaunchedEffect(entry) {
                            entry.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                                searchViewModel.keepEncoderReady()
                            }
                        }
                        val historyViewModel: SearchHistoryViewModel = hiltViewModel()
                        val historyState by historyViewModel.state.collectAsStateWithLifecycle()
                        val searchState by searchViewModel.state.collectAsStateWithLifecycle()
                        SearchScreen(
                            state = searchState,
                            onQueryChanged = { query ->
                                searchViewModel.updateQuery(query, rootSettings.searchAsYouType)
                            },
                            historyState = historyState,
                            onConfirmQuery = {
                                searchViewModel.submitQuery()
                                val current = searchViewModel.state.value
                                if (current.submitted) historyViewModel.record(current.query)
                            },
                            onRemoveQuery = historyViewModel::removeQuery,
                            onBack = {
                                if (
                                    navController.currentBackStackEntry === entry &&
                                        navController.previousBackStackEntry != null
                                ) {
                                    searchViewModel.abandonCurrentSearch()
                                    backFrom(entry)
                                }
                            },
                            onMemeClick = { result ->
                                searchViewModel.open(result)
                                navController.currentBackStackEntry
                                    ?.savedStateHandle
                                    ?.set(
                                        SEARCH_CANDIDATE_IDS_KEY,
                                        ArrayList(searchState.results.map { it.meme.id }),
                                    )
                                navController.navigate(
                                    "viewer/${result.meme.id}?searchId=${result.searchId}" +
                                        "&rank=${result.rank}&impressionAtMs=${result.impressionAtMs}"
                                )
                            },
                        )
                    }
                    composable(
                        route =
                            "viewer/{memeId}?searchId={searchId}&rank={rank}&impressionAtMs={impressionAtMs}",
                        arguments =
                            listOf(
                                navArgument("searchId") {
                                    type = NavType.StringType
                                    nullable = true
                                    defaultValue = null
                                },
                                navArgument("rank") {
                                    type = NavType.IntType
                                    defaultValue = -1
                                },
                                navArgument("impressionAtMs") {
                                    type = NavType.LongType
                                    defaultValue = -1L
                                },
                            ),
                    ) { entry ->
                        val libraryViewModel: LibraryViewModel = hiltViewModel()
                        LibraryActionErrors(libraryViewModel)
                        val loadedMemes by libraryViewModel.memes.collectAsStateWithLifecycle()
                        val memes = loadedMemes.orEmpty()
                        val memeId = entry.arguments?.getString("memeId")?.toLongOrNull()
                        val searchId = entry.arguments?.getString("searchId")
                        val rank = entry.arguments?.getInt("rank") ?: -1
                        val impressionAtMs = entry.arguments?.getLong("impressionAtMs") ?: -1L
                        val searchCandidateIds =
                            remember(entry) {
                                navController.previousBackStackEntry
                                    ?.savedStateHandle
                                    ?.get<ArrayList<Long>>(SEARCH_CANDIDATE_IDS_KEY)
                                    ?.toList()
                            }
                        val memesById = memes.associateBy(Meme::id)
                        val candidateMemes = searchCandidateIds?.mapNotNull { candidateId ->
                            memesById[candidateId]
                        }
                        val searchRankByMemeId =
                            searchCandidateIds
                                ?.mapIndexed { index, candidateId -> candidateId to index + 1 }
                                ?.toMap()
                        if (memeId != null)
                            LibraryViewer(
                                memes = if (searchId != null) candidateMemes.orEmpty() else memes,
                                initialId = memeId,
                                onDeleted = { id ->
                                    navController.previousBackStackEntry?.savedStateHandle?.let {
                                        state ->
                                        val old =
                                            state.get<ArrayList<Long>>(REMOVED_IDS_KEY).orEmpty()
                                        state[REMOVED_IDS_KEY] = ArrayList(old + id)
                                    }
                                },
                                viewModel = libraryViewModel,
                                onBack = { backFrom(entry) },
                                onCopy = { meme ->
                                    val actionRank = searchRankByMemeId?.get(meme.id) ?: rank
                                    if (searchId != null && actionRank > 0 && impressionAtMs > 0) {
                                        libraryViewModel.recordSearchCopy(
                                            searchId,
                                            meme,
                                            actionRank,
                                            impressionAtMs,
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
                                            impressionAtMs,
                                        )
                                    }
                                },
                                onFavorite = { meme, isFavorite ->
                                    val actionRank = searchRankByMemeId?.get(meme.id) ?: rank
                                    if (
                                        isFavorite &&
                                            searchId != null &&
                                            actionRank > 0 &&
                                            impressionAtMs > 0
                                    ) {
                                        libraryViewModel.recordSearchFavorite(
                                            searchId,
                                            meme,
                                            actionRank,
                                            impressionAtMs,
                                        )
                                    }
                                },
                            )
                    }
                    composable(
                        route = "settings?tab={tab}",
                        arguments =
                            listOf(
                                navArgument("tab") {
                                    type = NavType.StringType
                                    nullable = true
                                    defaultValue = null
                                }
                            ),
                    ) { entry ->
                        SettingsScreen(
                            appUpdateState = appUpdateState,
                            modelUpdateState = modelUpdateState,
                            openUpdates = entry.arguments?.getString("tab") == "updates",
                            appUpdateViewModel = appUpdateViewModel,
                            modelUpdateViewModel = modelUpdateViewModel,
                            onThemeChange = ::changeTheme,
                            onBack = { backFrom(entry) },
                            onDeveloper = { navController.navigate("developer") },
                            onComponents = { navController.navigate("components") },
                            onTrash = { navController.navigate("trash") },
                            onOriginals = { navController.navigate("originals") },
                        )
                    }
                    composable("components") { entry ->
                        ComponentGallery(
                            initialDark = darkTheme,
                            developerModeEnabled = rootSettings.developerModeEnabled,
                            onBack = { backFrom(entry) },
                            onEnableDeveloperMode = rootSettingsViewModel::enableDeveloperMode,
                        )
                    }
                    composable("developer") { entry ->
                        val developerViewModel: DeveloperViewModel = hiltViewModel()
                        DeveloperScreen(
                            viewModel = developerViewModel,
                            onDisableDeveloperMode = {
                                if (
                                    navController.currentBackStackEntry === entry &&
                                        navController.previousBackStackEntry != null
                                ) {
                                    rootSettingsViewModel.disableDeveloperMode()
                                    backFrom(entry)
                                }
                            },
                            onBack = { backFrom(entry) },
                        )
                    }
                    for (mode in BrowserMode.entries) {
                        composable(mode.route) { entry ->
                            MediaBrowser(
                                mode = mode,
                                onBack = { backFrom(entry) },
                                onPick = { sources, explicit ->
                                    if (backFrom(entry)) {
                                        importViewModel.setSources(sources, explicit)
                                        navController.navigate("import")
                                    }
                                },
                            )
                        }
                    }
                    composable("import") {
                        ImportScreen(
                            importState,
                            importViewModel,
                            deleteOriginals = rootSettings.deleteOriginals,
                            onClose = {
                                if (navController.currentDestination?.route == "import") {
                                    navController.popBackStack("library", inclusive = false)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryActionErrors(viewModel: LibraryViewModel) {
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(viewModel, context) {
        viewModel.errors.collect { message ->
            android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT)
                .show()
        }
    }
}

package ru.landilf.memeorganizer.presentation

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.model.settings.ThemeMode
import ru.landilf.memeorganizer.domain.model.settings.UpdateCheckPeriod
import ru.landilf.memeorganizer.presentation.common.AppLinearProgressIndicator as LinearProgressIndicator
import ru.landilf.memeorganizer.presentation.common.AppSwitch
import ru.landilf.memeorganizer.presentation.common.LocalAlternativeDropdownMenus
import ru.landilf.memeorganizer.presentation.common.OperationDialog
import ru.landilf.memeorganizer.presentation.importing.ImportScreen
import ru.landilf.memeorganizer.presentation.importing.ImportViewModel
import ru.landilf.memeorganizer.presentation.indexing.IndexingHistoryScreen
import ru.landilf.memeorganizer.presentation.library.LibraryViewModel
import ru.landilf.memeorganizer.presentation.library.LibraryViewer
import ru.landilf.memeorganizer.presentation.search.SearchScreen
import ru.landilf.memeorganizer.presentation.search.SearchViewModel
import ru.landilf.memeorganizer.presentation.settings.AppSettingsViewModel
import ru.landilf.memeorganizer.presentation.settings.AppUpdateDialog
import ru.landilf.memeorganizer.presentation.settings.AppUpdateNotice
import ru.landilf.memeorganizer.presentation.settings.AppUpdateViewModel
import ru.landilf.memeorganizer.presentation.settings.AutomaticBackupSection
import ru.landilf.memeorganizer.presentation.settings.AutomaticBackupViewModel
import ru.landilf.memeorganizer.presentation.settings.DeveloperScreen
import ru.landilf.memeorganizer.presentation.settings.DeveloperViewModel
import ru.landilf.memeorganizer.presentation.settings.LibraryBackupSection
import ru.landilf.memeorganizer.presentation.settings.LibraryBackupViewModel
import ru.landilf.memeorganizer.presentation.settings.ModelSettingsViewModel
import ru.landilf.memeorganizer.presentation.settings.ModelStatus
import ru.landilf.memeorganizer.presentation.settings.ModelUpdateDialog
import ru.landilf.memeorganizer.presentation.settings.ModelUpdateNotice
import ru.landilf.memeorganizer.presentation.settings.ModelUpdateViewModel
import ru.landilf.memeorganizer.presentation.settings.SettingsButtonLabel
import ru.landilf.memeorganizer.presentation.settings.SettingsDescription
import ru.landilf.memeorganizer.presentation.settings.SettingsRadioGroup
import ru.landilf.memeorganizer.presentation.settings.SettingsSectionTitle
import ru.landilf.memeorganizer.presentation.settings.SettingsSubsectionTitle
import ru.landilf.memeorganizer.presentation.settings.ThemeSettingsSection
import ru.landilf.memeorganizer.presentation.theme.AppSpacing
import ru.landilf.memeorganizer.presentation.theme.MemeOrganizerTheme
import ru.landilf.memeorganizer.presentation.theme.ThemeTransition
import ru.landilf.memeorganizer.presentation.theme.rememberThemeTransitionState

private enum class SettingsTab(@StringRes val title: Int) {
    General(R.string.settings_tab_general),
    Updates(R.string.settings_tab_updates),
    Backup(R.string.settings_tab_backup),
    Other(R.string.settings_tab_other),
}

private const val SEARCH_CANDIDATE_IDS_KEY = "search_candidate_ids"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun AppRoot(
    sharedMediaSources: Flow<List<String>> = kotlinx.coroutines.flow.emptyFlow(),
    openOperationHistory: Flow<Unit> = kotlinx.coroutines.flow.emptyFlow(),
    onFirstFrameReady: () -> Unit = {},
) {
    val navController = rememberNavController()
    fun backFrom(entry: NavBackStackEntry): Boolean {
        if (
            navController.currentBackStackEntry !== entry ||
                navController.previousBackStackEntry == null
        )
            return false
        return navController.popBackStack()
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
            importViewModel.setSources(sources)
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
            LocalAlternativeDropdownMenus provides rootSettings.alternativeDropdownMenus
        ) {
            ThemeTransition(themeTransition, darkTheme) {
                NavHost(navController = navController, startDestination = "library") {
                    composable("library") {
                        val libraryViewModel: LibraryViewModel = hiltViewModel()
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
                            onFilesSelected = { sources ->
                                importViewModel.setSources(sources)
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
                            entry.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                                searchViewModel.keepEncoderReady()
                            }
                        }
                        val searchState by searchViewModel.state.collectAsStateWithLifecycle()
                        SearchScreen(
                            state = searchState,
                            onQueryChanged = searchViewModel::updateQuery,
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
                        val loadedMemes by libraryViewModel.memes.collectAsStateWithLifecycle()
                        val loadedAlbums by libraryViewModel.albums.collectAsStateWithLifecycle()
                        val memes = loadedMemes.orEmpty()
                        val albums = loadedAlbums.orEmpty()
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
                        val candidateMemes =
                            searchCandidateIds?.mapNotNull { candidateId -> memesById[candidateId] }
                        val searchRankByMemeId =
                            searchCandidateIds
                                ?.mapIndexed { index, candidateId -> candidateId to index + 1 }
                                ?.toMap()
                        if (memeId != null)
                            LibraryViewer(
                                memes = if (searchId != null) candidateMemes.orEmpty() else memes,
                                albums = albums,
                                initialId = memeId,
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
                        val modelViewModel: ModelSettingsViewModel = hiltViewModel()
                        val appSettingsViewModel: AppSettingsViewModel = hiltViewModel()
                        val libraryBackupViewModel: LibraryBackupViewModel = hiltViewModel()
                        val automaticBackupViewModel: AutomaticBackupViewModel = hiltViewModel()
                        val modelStatus by modelViewModel.status.collectAsStateWithLifecycle()
                        val appSettings by
                            appSettingsViewModel.settings.collectAsStateWithLifecycle()
                        val modelPicker =
                            rememberLauncherForActivityResult(
                                ActivityResultContracts.OpenDocument()
                            ) { uri ->
                                if (uri != null) modelViewModel.install(uri)
                            }
                        val settingsTabs = SettingsTab.entries
                        val settingsPager =
                            rememberPagerState(
                                initialPage =
                                    if (entry.arguments?.getString("tab") == "updates")
                                        SettingsTab.Updates.ordinal
                                    else 0,
                                pageCount = { settingsTabs.size },
                            )
                        val settingsScope = rememberCoroutineScope()
                        var manualUpdateCheck by rememberSaveable { mutableStateOf<String?>(null) }
                        val checkInProgress =
                            when (manualUpdateCheck) {
                                "app" -> appUpdateState.checking
                                "model" -> modelUpdateState.checking
                                else -> false
                            }
                        val checkNotice =
                            when (manualUpdateCheck) {
                                "app" ->
                                    when (appUpdateState.notice) {
                                        AppUpdateNotice.None -> null
                                        AppUpdateNotice.UpToDate ->
                                            R.string.settings_app_update_up_to_date
                                        AppUpdateNotice.Offline ->
                                            R.string.settings_model_update_offline
                                        AppUpdateNotice.RateLimited ->
                                            R.string.settings_update_rate_limited
                                        AppUpdateNotice.Incompatible ->
                                            R.string.settings_app_update_incompatible
                                        AppUpdateNotice.PermissionDenied ->
                                            R.string.settings_app_update_permission_denied
                                        AppUpdateNotice.Error -> R.string.settings_app_update_error
                                    }
                                "model" ->
                                    when (modelUpdateState.notice) {
                                        ModelUpdateNotice.None -> null
                                        ModelUpdateNotice.UpToDate ->
                                            R.string.settings_model_update_up_to_date
                                        ModelUpdateNotice.Offline ->
                                            R.string.settings_model_update_offline
                                        ModelUpdateNotice.RateLimited ->
                                            R.string.settings_update_rate_limited
                                        ModelUpdateNotice.Installed ->
                                            R.string.settings_model_update_installed
                                        ModelUpdateNotice.InsufficientStorage ->
                                            R.string.settings_model_storage_error
                                        ModelUpdateNotice.Incompatible ->
                                            R.string.settings_model_incompatible
                                        ModelUpdateNotice.NetworkError ->
                                            R.string.model_download_network_error
                                        ModelUpdateNotice.HttpError ->
                                            R.string.settings_model_update_error
                                        ModelUpdateNotice.Error ->
                                            R.string.settings_model_update_error
                                    }
                                else -> null
                            }
                        LaunchedEffect(
                            manualUpdateCheck,
                            appUpdateState.available,
                            modelUpdateState.available,
                        ) {
                            if (
                                (manualUpdateCheck == "app" && appUpdateState.available != null) ||
                                    (manualUpdateCheck == "model" &&
                                        modelUpdateState.available != null)
                            )
                                manualUpdateCheck = null
                        }
                        if (
                            manualUpdateCheck != null &&
                                (checkInProgress || checkNotice != null) &&
                                !(manualUpdateCheck == "app" && appUpdateState.available != null) &&
                                !(manualUpdateCheck == "model" &&
                                    modelUpdateState.available != null)
                        ) {
                            OperationDialog(
                                title =
                                    stringResource(
                                        if (manualUpdateCheck == "app")
                                            R.string.settings_app_updates
                                        else R.string.settings_model_package
                                    ),
                                busy = checkInProgress,
                                onCancel = {
                                    if (manualUpdateCheck == "app") appUpdateViewModel.cancelCheck()
                                    else modelUpdateViewModel.cancelCheck()
                                    manualUpdateCheck = null
                                },
                                onDismiss = { manualUpdateCheck = null },
                            ) {
                                if (checkInProgress) {
                                    Column {
                                        Text(
                                            stringResource(R.string.settings_model_update_checking)
                                        )
                                        LinearProgressIndicator(
                                            Modifier.fillMaxWidth()
                                                .padding(top = AppSpacing.section)
                                        )
                                    }
                                } else checkNotice?.let { Text(stringResource(it)) }
                            }
                        }
                        Scaffold(
                            topBar = {
                                Column {
                                    TopAppBar(
                                        title = {},
                                        navigationIcon = {
                                            IconButton(onClick = { backFrom(entry) }) {
                                                Icon(
                                                    Icons.AutoMirrored.Filled.ArrowBack,
                                                    contentDescription =
                                                        stringResource(R.string.back_button),
                                                )
                                            }
                                        },
                                    )
                                    ScrollableTabRow(
                                        selectedTabIndex = settingsPager.currentPage,
                                        edgePadding = 0.dp,
                                    ) {
                                        settingsTabs.forEachIndexed { index, tab ->
                                            Tab(
                                                selected = settingsPager.currentPage == index,
                                                onClick = {
                                                    settingsScope.launch {
                                                        settingsPager.animateScrollToPage(index)
                                                    }
                                                },
                                                text = { Text(stringResource(tab.title)) },
                                            )
                                        }
                                    }
                                }
                            }
                        ) { padding ->
                            HorizontalPager(
                                state = settingsPager,
                                modifier = Modifier.fillMaxSize().padding(padding),
                            ) { page ->
                                Column(
                                    modifier =
                                        Modifier.fillMaxSize()
                                            .verticalScroll(rememberScrollState())
                                            .padding(AppSpacing.screen)
                                ) {
                                    when (settingsTabs[page]) {
                                        SettingsTab.General -> {
                                            ThemeSettingsSection(
                                                selected = appSettings.themeMode,
                                                onSelect = ::changeTheme,
                                            )
                                            HorizontalDivider(
                                                Modifier.padding(vertical = AppSpacing.section)
                                            )
                                            SettingsSectionTitle(
                                                stringResource(
                                                    R.string.settings_dropdown_menu_style
                                                )
                                            )
                                            SettingsRadioGroup(
                                                options = listOf(false, true),
                                                selected = appSettings.alternativeDropdownMenus,
                                                onSelect =
                                                    appSettingsViewModel::
                                                        setAlternativeDropdownMenus,
                                                label = { alternative ->
                                                    stringResource(
                                                        if (alternative)
                                                            R.string
                                                                .settings_dropdown_menu_style_panel
                                                        else
                                                            R.string
                                                                .settings_dropdown_menu_style_floating
                                                    )
                                                },
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    stringResource(
                                                        R.string.settings_expandable_sort_menu
                                                    ),
                                                    modifier = Modifier.weight(1f),
                                                )
                                                AppSwitch(
                                                    checked = appSettings.expandableSortMenu,
                                                    onCheckedChange =
                                                        appSettingsViewModel::setExpandableSortMenu,
                                                )
                                            }
                                            SettingsDescription(
                                                stringResource(
                                                    R.string
                                                        .settings_expandable_sort_menu_description
                                                )
                                            )
                                            HorizontalDivider(
                                                Modifier.padding(vertical = AppSpacing.section)
                                            )
                                            SettingsSectionTitle(
                                                stringResource(R.string.settings_system_albums)
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    stringResource(R.string.albums_recently_added),
                                                    modifier = Modifier.weight(1f),
                                                )
                                                AppSwitch(
                                                    checked = appSettings.showRecentlyAddedAlbum,
                                                    onCheckedChange =
                                                        appSettingsViewModel::
                                                            setRecentlyAddedAlbumVisible,
                                                )
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    stringResource(R.string.albums_recently_used),
                                                    modifier = Modifier.weight(1f),
                                                )
                                                AppSwitch(
                                                    checked = appSettings.showRecentlyUsedAlbum,
                                                    onCheckedChange =
                                                        appSettingsViewModel::
                                                            setRecentlyUsedAlbumVisible,
                                                )
                                            }
                                        }
                                        SettingsTab.Updates -> {
                                            SettingsSectionTitle(
                                                stringResource(R.string.settings_app_updates)
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    stringResource(
                                                        R.string.settings_automatic_update_checks
                                                    ),
                                                    modifier = Modifier.weight(1f),
                                                )
                                                AppSwitch(
                                                    checked =
                                                        appSettings.automaticUpdateChecksEnabled,
                                                    onCheckedChange =
                                                        appSettingsViewModel::
                                                            setAutomaticUpdateChecksEnabled,
                                                )
                                            }
                                            SettingsDescription(
                                                stringResource(
                                                    R.string
                                                        .settings_automatic_update_checks_description
                                                ),
                                                modifier =
                                                    Modifier.padding(top = AppSpacing.caption),
                                            )
                                            SettingsSubsectionTitle(
                                                stringResource(
                                                    R.string.settings_update_check_period
                                                ),
                                                modifier =
                                                    Modifier.padding(top = AppSpacing.section),
                                            )
                                            SettingsRadioGroup(
                                                options = UpdateCheckPeriod.entries,
                                                selected = appSettings.updateCheckPeriod,
                                                onSelect =
                                                    appSettingsViewModel::setUpdateCheckPeriod,
                                                enabled = appSettings.automaticUpdateChecksEnabled,
                                                label = { period ->
                                                    stringResource(
                                                        when (period) {
                                                            UpdateCheckPeriod.Every3Days ->
                                                                R.string
                                                                    .settings_automatic_backup_period_3_days
                                                            UpdateCheckPeriod.Weekly ->
                                                                R.string
                                                                    .settings_automatic_backup_period_week
                                                            UpdateCheckPeriod.Every2Weeks ->
                                                                R.string
                                                                    .settings_automatic_backup_period_2_weeks
                                                        }
                                                    )
                                                },
                                            )
                                            OutlinedButton(
                                                onClick = {
                                                    manualUpdateCheck = "app"
                                                    appUpdateViewModel.checkForUpdates()
                                                },
                                                enabled =
                                                    !appUpdateState.checking &&
                                                        appUpdateState.downloadProgress == null,
                                                modifier =
                                                    Modifier.fillMaxWidth()
                                                        .padding(top = AppSpacing.subsection),
                                            ) {
                                                SettingsButtonLabel(
                                                    stringResource(
                                                        R.string.settings_app_check_update
                                                    )
                                                )
                                            }
                                            HorizontalDivider(
                                                Modifier.padding(vertical = AppSpacing.section)
                                            )
                                            SettingsSectionTitle(
                                                stringResource(R.string.settings_model_package)
                                            )
                                            SettingsDescription(
                                                stringResource(
                                                    when (modelStatus) {
                                                        ModelStatus.Checking ->
                                                            R.string.settings_model_checking
                                                        ModelStatus.NotInstalled ->
                                                            R.string.settings_model_not_installed
                                                        ModelStatus.Installing ->
                                                            R.string.settings_model_installing
                                                        ModelStatus.Installed ->
                                                            R.string.settings_model_installed
                                                        ModelStatus.InsufficientStorage ->
                                                            R.string.settings_model_storage_error
                                                        ModelStatus.Incompatible ->
                                                            R.string.settings_model_incompatible
                                                        ModelStatus.Error ->
                                                            R.string.settings_model_error
                                                    }
                                                ),
                                                modifier =
                                                    Modifier.padding(top = AppSpacing.caption),
                                            )
                                            if (
                                                modelStatus == ModelStatus.Installing ||
                                                    modelStatus == ModelStatus.Checking
                                            ) {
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
                                                            "*/*",
                                                        )
                                                    )
                                                },
                                                enabled =
                                                    modelStatus != ModelStatus.Installing &&
                                                        modelStatus != ModelStatus.Checking,
                                                modifier =
                                                    Modifier.fillMaxWidth()
                                                        .padding(top = AppSpacing.subsection),
                                            ) {
                                                SettingsButtonLabel(
                                                    stringResource(R.string.settings_model_choose)
                                                )
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    manualUpdateCheck = "model"
                                                    modelUpdateViewModel.checkForUpdates()
                                                },
                                                enabled =
                                                    !modelUpdateState.checking &&
                                                        modelUpdateState.progress == null,
                                                modifier =
                                                    Modifier.fillMaxWidth()
                                                        .padding(top = AppSpacing.subsection),
                                            ) {
                                                SettingsButtonLabel(
                                                    stringResource(
                                                        R.string.settings_model_check_update
                                                    )
                                                )
                                            }
                                        }
                                        SettingsTab.Backup -> {
                                            LibraryBackupSection(libraryBackupViewModel)
                                            HorizontalDivider(
                                                Modifier.padding(vertical = AppSpacing.section)
                                            )
                                            AutomaticBackupSection(automaticBackupViewModel)
                                        }
                                        SettingsTab.Other -> {
                                            if (appSettings.developerModeEnabled) {
                                                OutlinedButton(
                                                    onClick = {
                                                        navController.navigate("developer")
                                                    },
                                                    modifier = Modifier.fillMaxWidth(),
                                                ) {
                                                    SettingsButtonLabel(
                                                        stringResource(R.string.settings_developer)
                                                    )
                                                }
                                            }
                                            OutlinedButton(
                                                onClick = { navController.navigate("components") },
                                                modifier =
                                                    Modifier.fillMaxWidth()
                                                        .padding(top = AppSpacing.element),
                                            ) {
                                                SettingsButtonLabel(
                                                    stringResource(
                                                        R.string.settings_theme_components
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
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
                    composable("import") {
                        ImportScreen(
                            importState,
                            importViewModel,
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

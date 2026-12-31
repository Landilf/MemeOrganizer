package ru.landilf.memeorganizer.presentation

import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import ru.landilf.memeorganizer.domain.model.settings.AppSettings
import ru.landilf.memeorganizer.presentation.importing.ImportUiState
import ru.landilf.memeorganizer.presentation.importing.ImportViewModel
import ru.landilf.memeorganizer.presentation.indexing.IndexingHistoryScreen
import ru.landilf.memeorganizer.presentation.library.LibraryViewModel
import ru.landilf.memeorganizer.presentation.settings.AppSettingsViewModel

internal fun NavGraphBuilder.libraryDestination(
    navController: NavHostController,
    rootSettings: AppSettings,
    importViewModel: ImportViewModel,
    importState: ImportUiState,
) {
    screenDestination("library") {
        val libraryViewModel: LibraryViewModel = hiltViewModel()
        LibraryActionErrors(libraryViewModel)
        val appSettingsViewModel: AppSettingsViewModel = hiltViewModel()
        val loadedMemes by libraryViewModel.memes.collectAsStateWithLifecycle()
        val loadedAlbums by libraryViewModel.albums.collectAsStateWithLifecycle()
        val indexingStatuses by libraryViewModel.indexingStatuses.collectAsStateWithLifecycle()
        val manualIndexingInProgress by
            libraryViewModel.manualIndexingInProgress.collectAsStateWithLifecycle()
        val indexingProgress by libraryViewModel.indexingProgress.collectAsStateWithLifecycle()
        MainTabsScreen(
            onSettingsClick = { navController.navigate("settings") },
            onSearchClick = { navController.navigate("search") },
            onIndexingHistoryClick = { navController.navigate("indexingHistory") },
            onOpenModelSettings = { navController.navigate("settings?tab=updates") },
            onGallery = { navController.navigate("gallery") },
            onFilesSelected = { sources ->
                importViewModel.setSources(sources, explicitPick = true, persistAccess = true)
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
            onLibrarySortDirectionSelected = appSettingsViewModel::setLibrarySortDirection,
            summary =
                importState.summary.takeIf {
                    importState.sources.isEmpty() && !importState.importing
                },
            onSummaryShown = importViewModel::clearSummary,
        )
    }
}

internal fun NavGraphBuilder.indexingHistoryDestination(
    navController: NavHostController,
    backFrom: (NavBackStackEntry) -> Boolean,
) {
    screenDestination("indexingHistory") { entry ->
        val libraryViewModel: LibraryViewModel = hiltViewModel()
        val runs by libraryViewModel.indexingRuns.collectAsStateWithLifecycle()
        val updateRuns by libraryViewModel.updateRuns.collectAsStateWithLifecycle()
        val progress by libraryViewModel.indexingProgress.collectAsStateWithLifecycle()
        val queuePaused by libraryViewModel.indexingQueuePaused.collectAsStateWithLifecycle()
        val clearError by libraryViewModel.indexingHistoryClearError.collectAsStateWithLifecycle()
        val modelAvailable by libraryViewModel.modelAvailable.collectAsStateWithLifecycle()
        val activeStages by libraryViewModel.indexingStages.collectAsStateWithLifecycle()
        val estimateData by libraryViewModel.indexingEstimateData.collectAsStateWithLifecycle()
        IndexingHistoryScreen(
            progress = progress,
            runs = runs.orEmpty(),
            updateRuns = updateRuns,
            loading = runs == null,
            activeStages = activeStages.values.toList(),
            estimateData = estimateData,
            queuePaused = queuePaused,
            waitingForModel = modelAvailable == false && progress != null,
            onOpenModelSettings = { navController.navigate("settings?tab=updates") },
            onPauseQueue = libraryViewModel::pauseIndexingQueue,
            onResumeQueue = libraryViewModel::resumeIndexingQueue,
            onCancelQueue = libraryViewModel::cancelIndexingQueue,
            clearError = clearError,
            onClearHistory = libraryViewModel::clearIndexingHistory,
            onDismissClearError = libraryViewModel::dismissIndexingHistoryClearError,
            onBack = { backFrom(entry) },
        )
    }
}

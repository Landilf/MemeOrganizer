package ru.landilf.memeorganizer.presentation

import android.app.Activity
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.flow.Flow
import ru.landilf.memeorganizer.domain.model.settings.ThemeMode
import ru.landilf.memeorganizer.presentation.common.LocalAlternativeDropdownMenus
import ru.landilf.memeorganizer.presentation.importing.ImportScreen
import ru.landilf.memeorganizer.presentation.importing.ImportViewModel
import ru.landilf.memeorganizer.presentation.library.LibraryViewModel
import ru.landilf.memeorganizer.presentation.library.LocalSystemShareMenu
import ru.landilf.memeorganizer.presentation.media.BrowserMode
import ru.landilf.memeorganizer.presentation.media.MediaBrowser
import ru.landilf.memeorganizer.presentation.settings.AppSettingsViewModel
import ru.landilf.memeorganizer.presentation.settings.AppUpdateDialog
import ru.landilf.memeorganizer.presentation.settings.AppUpdateViewModel
import ru.landilf.memeorganizer.presentation.settings.DeveloperScreen
import ru.landilf.memeorganizer.presentation.settings.DeveloperViewModel
import ru.landilf.memeorganizer.presentation.settings.ModelUpdateDialog
import ru.landilf.memeorganizer.presentation.settings.ModelUpdateViewModel
import ru.landilf.memeorganizer.presentation.settings.SettingsScreen
import ru.landilf.memeorganizer.presentation.theme.LocalMediaViewerCount
import ru.landilf.memeorganizer.presentation.theme.MemeOrganizerTheme
import ru.landilf.memeorganizer.presentation.theme.ThemeTransition
import ru.landilf.memeorganizer.presentation.theme.rememberThemeTransitionState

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
    val viewers = remember { mutableIntStateOf(0) }
    val viewingMedia = viewers.intValue > 0
    val lightBars = !darkTheme && !viewingMedia
    if (viewingMedia) {
        val activity = view.context as? ComponentActivity
        DisposableEffect(activity) {
            val transparent = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            activity?.enableEdgeToEdge(
                statusBarStyle = transparent,
                navigationBarStyle = transparent,
            )
            onDispose { activity?.enableEdgeToEdge() }
        }
    }
    SideEffect {
        (view.context as? Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = lightBars
                isAppearanceLightNavigationBars = lightBars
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
            LocalMediaViewerCount provides viewers,
            LocalSystemShareMenu provides rootSettings.systemShareMenu,
            LocalAlternativeDropdownMenus provides rootSettings.alternativeDropdownMenus,
            ru.landilf.memeorganizer.presentation.library.LocalUseTrash provides
                rootSettings.useTrash,
        ) {
            ThemeTransition(themeTransition, darkTheme) {
                NavHost(navController = navController, startDestination = "library") {
                    libraryDestination(navController, rootSettings, importViewModel, importState)
                    indexingHistoryDestination(navController, ::backFrom)
                    searchDestinations(navController, rootSettings.searchAsYouType, ::backFrom)
                    screenDestination(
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
                            appSettings = rootSettings,
                            appSettingsViewModel = rootSettingsViewModel,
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
                    screenDestination("components") { entry ->
                        ComponentGallery(
                            initialDark = darkTheme,
                            developerModeEnabled = rootSettings.developerModeEnabled,
                            onBack = { backFrom(entry) },
                            onEnableDeveloperMode = rootSettingsViewModel::enableDeveloperMode,
                        )
                    }
                    screenDestination("developer") { entry ->
                        val developerViewModel: DeveloperViewModel = hiltViewModel()
                        DeveloperScreen(
                            settings = rootSettings,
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
                        screenDestination(mode.route) { entry ->
                            fun acceptSelection(sources: List<String>, fromSystemPicker: Boolean) {
                                if (backFrom(entry)) {
                                    importViewModel.setSources(
                                        sources,
                                        explicitPick = !fromSystemPicker,
                                        persistAccess = fromSystemPicker,
                                    )
                                    navController.navigate("import")
                                }
                            }
                            MediaBrowser(
                                mode = mode,
                                onBack = { backFrom(entry) },
                                onPick = { acceptSelection(it, fromSystemPicker = false) },
                                onSystemPick = { acceptSelection(it, fromSystemPicker = true) },
                            )
                        }
                    }
                    screenDestination("import") {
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
internal fun LibraryActionErrors(viewModel: LibraryViewModel) {
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(viewModel, context) {
        viewModel.errors.collect { message ->
            android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT)
                .show()
        }
    }
}

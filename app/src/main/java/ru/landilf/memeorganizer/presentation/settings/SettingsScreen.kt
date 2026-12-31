package ru.landilf.memeorganizer.presentation.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.settings.AppSettings
import ru.landilf.memeorganizer.domain.model.settings.ThemeMode
import ru.landilf.memeorganizer.presentation.common.AnimatedSection
import ru.landilf.memeorganizer.presentation.common.AppLinearProgressIndicator as LinearProgressIndicator
import ru.landilf.memeorganizer.presentation.common.BackButton
import ru.landilf.memeorganizer.presentation.common.ButtonLabel
import ru.landilf.memeorganizer.presentation.common.LocalSectionAnimationsEnabled
import ru.landilf.memeorganizer.presentation.common.OperationDialog
import ru.landilf.memeorganizer.presentation.theme.AppSpacing
import ru.landilf.memeorganizer.presentation.theme.appTopBarColors

private enum class SettingsTab(@param:StringRes val title: Int) {
    General(R.string.settings_tab_general),
    Updates(R.string.settings_tab_updates),
    Backup(R.string.settings_tab_backup),
    Storage(R.string.settings_storage),
    Other(R.string.settings_tab_other),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun SettingsScreen(
    appSettings: AppSettings,
    appSettingsViewModel: AppSettingsViewModel,
    openUpdates: Boolean,
    appUpdateState: AppUpdateUiState,
    modelUpdateState: ModelUpdateUiState,
    appUpdateViewModel: AppUpdateViewModel,
    modelUpdateViewModel: ModelUpdateViewModel,
    onThemeChange: (ThemeMode) -> Unit,
    onBack: () -> Unit,
    onDeveloper: () -> Unit,
    onComponents: () -> Unit,
    onTrash: () -> Unit,
    onOriginals: () -> Unit,
) {
    val modelViewModel: ModelSettingsViewModel = hiltViewModel()
    val libraryBackupViewModel: LibraryBackupViewModel = hiltViewModel()
    val automaticBackupViewModel: AutomaticBackupViewModel = hiltViewModel()
    val automaticStatus by automaticBackupViewModel.automaticStatus.collectAsStateWithLifecycle()
    val modelStatus by modelViewModel.status.collectAsStateWithLifecycle()
    val modelPicker =
        rememberLauncherForActivityResult(OpenModelArchive) { uri ->
            if (uri != null) modelViewModel.install(uri)
        }
    val settingsTabs = SettingsTab.entries
    val settingsPager =
        rememberPagerState(
            initialPage = if (openUpdates) SettingsTab.Updates.ordinal else 0,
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
                    AppUpdateNotice.UpToDate -> R.string.settings_app_update_up_to_date
                    AppUpdateNotice.Offline -> R.string.settings_model_update_offline
                    AppUpdateNotice.RateLimited -> R.string.settings_update_rate_limited
                    AppUpdateNotice.Incompatible -> R.string.settings_app_update_incompatible
                    AppUpdateNotice.PermissionDenied ->
                        R.string.settings_app_update_permission_denied
                    AppUpdateNotice.Error -> R.string.settings_app_update_error
                }
            "model" -> modelUpdateState.notice.message
            else -> null
        }
    LaunchedEffect(manualUpdateCheck, appUpdateState.available, modelUpdateState.available) {
        if (
            (manualUpdateCheck == "app" && appUpdateState.available != null) ||
                (manualUpdateCheck == "model" && modelUpdateState.available != null)
        )
            manualUpdateCheck = null
    }
    if (
        manualUpdateCheck != null &&
            (checkInProgress || checkNotice != null) &&
            !(manualUpdateCheck == "app" && appUpdateState.available != null) &&
            !(manualUpdateCheck == "model" && modelUpdateState.available != null)
    ) {
        OperationDialog(
            title =
                stringResource(
                    if (manualUpdateCheck == "app") R.string.settings_app_updates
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
                    Text(stringResource(R.string.settings_model_update_checking))
                    LinearProgressIndicator(
                        Modifier.fillMaxWidth().padding(top = AppSpacing.section)
                    )
                }
            } else checkNotice?.let { Text(stringResource(it)) }
        }
    }
    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    colors = appTopBarColors(),
                    title = {},
                    navigationIcon = { BackButton(onBack) },
                )
                SecondaryScrollableTabRow(
                    selectedTabIndex = settingsPager.currentPage,
                    containerColor = TabRowDefaults.primaryContainerColor,
                    contentColor = TabRowDefaults.primaryContentColor,
                    edgePadding = 0.dp,
                ) {
                    settingsTabs.forEachIndexed { index, tab ->
                        Tab(
                            selected = settingsPager.currentPage == index,
                            onClick = {
                                settingsScope.launch { settingsPager.animateScrollToPage(index) }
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
            val settled = !settingsPager.isScrollInProgress && settingsPager.settledPage == page
            SettingsPage(animateChanges = settled) {
                when (settingsTabs[page]) {
                    SettingsTab.General ->
                        GeneralSettingsTab(appSettings, appSettingsViewModel, onThemeChange)
                    SettingsTab.Updates ->
                        UpdatesSettingsTab(
                            appSettings,
                            appSettingsViewModel,
                            appUpdateState,
                            modelUpdateState,
                            modelStatus,
                            onCheckApp = {
                                manualUpdateCheck = "app"
                                appUpdateViewModel.checkForUpdates()
                            },
                            onCheckModel = {
                                manualUpdateCheck = "model"
                                modelUpdateViewModel.checkForUpdates()
                            },
                            onPickModel = {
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
                        )
                    SettingsTab.Backup -> {
                        LaunchedEffect(settled) {
                            if (settled) libraryBackupViewModel.refreshSafety()
                        }
                        LibraryBackupSection(libraryBackupViewModel)
                        SettingsSectionDivider()
                        AutomaticBackupSection(
                            viewModel = automaticBackupViewModel,
                            settings = appSettings,
                            automaticStatus = automaticStatus,
                        )
                    }
                    SettingsTab.Storage -> {
                        MediaStorageSettings(
                            appSettings,
                            appSettingsViewModel,
                            onTrash,
                            onOriginals,
                        )
                        StorageSection(
                            active = settingsPager.settledPage == page,
                            installerBusy =
                                appUpdateState.downloadProgress != null ||
                                    appUpdateState.downloadedApk != null,
                            onModels = {
                                settingsScope.launch {
                                    settingsPager.animateScrollToPage(SettingsTab.Updates.ordinal)
                                }
                            },
                        )
                    }
                    SettingsTab.Other -> {
                        AnimatedSection {
                            if (appSettings.developerModeEnabled) {
                                OutlinedButton(
                                    onClick = { onDeveloper() },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    ButtonLabel(stringResource(R.string.settings_developer))
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = { onComponents() },
                            modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.element),
                        ) {
                            ButtonLabel(stringResource(R.string.settings_theme_components))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsPage(animateChanges: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalSectionAnimationsEnabled provides animateChanges) {
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(AppSpacing.screen)
        ) {
            content()
        }
    }
}

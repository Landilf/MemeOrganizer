package ru.landilf.memeorganizer.presentation.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.settings.ThemeMode
import ru.landilf.memeorganizer.domain.model.settings.UpdateCheckPeriod
import ru.landilf.memeorganizer.presentation.common.AppLinearProgressIndicator as LinearProgressIndicator
import ru.landilf.memeorganizer.presentation.common.AppSwitch
import ru.landilf.memeorganizer.presentation.common.OperationDialog
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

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
    openUpdates: Boolean,
    appUpdateState: AppUpdateUiState,
    modelUpdateState: ModelUpdateUiState,
    appUpdateViewModel: AppUpdateViewModel,
    modelUpdateViewModel: ModelUpdateViewModel,
    onThemeChange: (ThemeMode) -> Unit,
    onBack: () -> Unit,
    onDeveloper: () -> Unit,
    onComponents: () -> Unit,
) {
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
            "model" ->
                when (modelUpdateState.notice) {
                    ModelUpdateNotice.None -> null
                    ModelUpdateNotice.UpToDate -> R.string.settings_model_update_up_to_date
                    ModelUpdateNotice.Offline -> R.string.settings_model_update_offline
                    ModelUpdateNotice.RateLimited -> R.string.settings_update_rate_limited
                    ModelUpdateNotice.Installed -> R.string.settings_model_update_installed
                    ModelUpdateNotice.InsufficientStorage -> R.string.settings_model_storage_error
                    ModelUpdateNotice.Incompatible -> R.string.settings_model_incompatible
                    ModelUpdateNotice.NetworkError -> R.string.model_download_network_error
                    ModelUpdateNotice.HttpError -> R.string.settings_model_update_error
                    ModelUpdateNotice.Error -> R.string.settings_model_update_error
                }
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
                    title = {},
                    navigationIcon = {
                        IconButton(onClick = { onBack() }) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.back_button),
                            )
                        }
                    },
                )
                ScrollableTabRow(selectedTabIndex = settingsPager.currentPage, edgePadding = 0.dp) {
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
                            onSelect = onThemeChange,
                        )
                        HorizontalDivider(Modifier.padding(vertical = AppSpacing.section))
                        SettingsSectionTitle(stringResource(R.string.settings_dropdown_menu_style))
                        SettingsRadioGroup(
                            options = listOf(false, true),
                            selected = appSettings.alternativeDropdownMenus,
                            onSelect = appSettingsViewModel::setAlternativeDropdownMenus,
                            label = { alternative ->
                                stringResource(
                                    if (alternative) R.string.settings_dropdown_menu_style_panel
                                    else R.string.settings_dropdown_menu_style_floating
                                )
                            },
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(R.string.settings_expandable_sort_menu),
                                modifier = Modifier.weight(1f),
                            )
                            AppSwitch(
                                checked = appSettings.expandableSortMenu,
                                onCheckedChange = appSettingsViewModel::setExpandableSortMenu,
                            )
                        }
                        SettingsDescription(
                            stringResource(R.string.settings_expandable_sort_menu_description)
                        )
                        HorizontalDivider(Modifier.padding(vertical = AppSpacing.section))
                        SettingsSectionTitle(stringResource(R.string.settings_system_albums))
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
                                onCheckedChange = appSettingsViewModel::setRecentlyAddedAlbumVisible,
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
                                onCheckedChange = appSettingsViewModel::setRecentlyUsedAlbumVisible,
                            )
                        }
                    }
                    SettingsTab.Updates -> {
                        SettingsSectionTitle(stringResource(R.string.settings_app_updates))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(R.string.settings_automatic_update_checks),
                                modifier = Modifier.weight(1f),
                            )
                            AppSwitch(
                                checked = appSettings.automaticUpdateChecksEnabled,
                                onCheckedChange =
                                    appSettingsViewModel::setAutomaticUpdateChecksEnabled,
                            )
                        }
                        SettingsDescription(
                            stringResource(R.string.settings_automatic_update_checks_description),
                            modifier = Modifier.padding(top = AppSpacing.caption),
                        )
                        SettingsSubsectionTitle(
                            stringResource(R.string.settings_update_check_period),
                            modifier = Modifier.padding(top = AppSpacing.section),
                        )
                        SettingsRadioGroup(
                            options = UpdateCheckPeriod.entries,
                            selected = appSettings.updateCheckPeriod,
                            onSelect = appSettingsViewModel::setUpdateCheckPeriod,
                            enabled = appSettings.automaticUpdateChecksEnabled,
                            label = { period ->
                                stringResource(
                                    when (period) {
                                        UpdateCheckPeriod.Every3Days ->
                                            R.string.settings_automatic_backup_period_3_days
                                        UpdateCheckPeriod.Weekly ->
                                            R.string.settings_automatic_backup_period_week
                                        UpdateCheckPeriod.Every2Weeks ->
                                            R.string.settings_automatic_backup_period_2_weeks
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
                                !appUpdateState.checking && appUpdateState.downloadProgress == null,
                            modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.subsection),
                        ) {
                            SettingsButtonLabel(stringResource(R.string.settings_app_check_update))
                        }
                        HorizontalDivider(Modifier.padding(vertical = AppSpacing.section))
                        SettingsSectionTitle(stringResource(R.string.settings_model_package))
                        SettingsDescription(
                            stringResource(
                                when (modelStatus) {
                                    ModelStatus.Checking -> R.string.settings_model_checking
                                    ModelStatus.NotInstalled ->
                                        R.string.settings_model_not_installed
                                    ModelStatus.Installing -> R.string.settings_model_installing
                                    ModelStatus.Installed -> R.string.settings_model_installed
                                    ModelStatus.InsufficientStorage ->
                                        R.string.settings_model_storage_error
                                    ModelStatus.Incompatible -> R.string.settings_model_incompatible
                                    ModelStatus.Error -> R.string.settings_model_error
                                }
                            ),
                            modifier = Modifier.padding(top = AppSpacing.caption),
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
                            modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.subsection),
                        ) {
                            SettingsButtonLabel(stringResource(R.string.settings_model_choose))
                        }
                        OutlinedButton(
                            onClick = {
                                manualUpdateCheck = "model"
                                modelUpdateViewModel.checkForUpdates()
                            },
                            enabled =
                                !modelUpdateState.checking && modelUpdateState.progress == null,
                            modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.subsection),
                        ) {
                            SettingsButtonLabel(
                                stringResource(R.string.settings_model_check_update)
                            )
                        }
                    }
                    SettingsTab.Backup -> {
                        LibraryBackupSection(libraryBackupViewModel)
                        HorizontalDivider(Modifier.padding(vertical = AppSpacing.section))
                        AutomaticBackupSection(automaticBackupViewModel)
                    }
                    SettingsTab.Storage -> StorageSection(
                        onModels = {
                            settingsScope.launch { settingsPager.animateScrollToPage(SettingsTab.Updates.ordinal) }
                        },
                    )
                    SettingsTab.Other -> {
                        if (appSettings.developerModeEnabled) {
                            OutlinedButton(
                                onClick = { onDeveloper() },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                SettingsButtonLabel(stringResource(R.string.settings_developer))
                            }
                        }
                        OutlinedButton(
                            onClick = { onComponents() },
                            modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.element),
                        ) {
                            SettingsButtonLabel(stringResource(R.string.settings_theme_components))
                        }
                    }
                }
            }
        }
    }
}

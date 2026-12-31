package ru.landilf.memeorganizer.presentation.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.settings.AppSettings
import ru.landilf.memeorganizer.domain.model.settings.ThemeMode
import ru.landilf.memeorganizer.presentation.common.AnimatedExpander
import ru.landilf.memeorganizer.presentation.common.ButtonLabel
import ru.landilf.memeorganizer.presentation.common.ConfirmationDialog
import ru.landilf.memeorganizer.presentation.search.SearchHistoryViewModel
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

@Composable
internal fun GeneralSettingsTab(
    appSettings: AppSettings,
    appSettingsViewModel: AppSettingsViewModel,
    onThemeChange: (ThemeMode) -> Unit,
) {
    ThemeSettingsSection(selected = appSettings.themeMode, onSelect = onThemeChange)
    SettingsSectionDivider()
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
    SettingsSwitchRow(
        label = stringResource(R.string.settings_expandable_sort_menu),
        checked = appSettings.expandableSortMenu,
        onCheckedChange = appSettingsViewModel::setExpandableSortMenu,
    )
    SettingsDescription(
        stringResource(R.string.settings_expandable_sort_menu_description),
        modifier = Modifier.padding(top = AppSpacing.caption),
    )
    SettingsSectionDivider()
    SettingsSectionTitle(stringResource(R.string.library_share))
    SettingsSwitchRow(
        label = stringResource(R.string.settings_system_share_menu),
        checked = appSettings.systemShareMenu,
        onCheckedChange = appSettingsViewModel::setSystemShareMenu,
    )
    SettingsDescription(stringResource(R.string.settings_share_menu_note))
    SettingsSectionDivider()
    ImportSettings(appSettings, appSettingsViewModel)
    SettingsSectionDivider()
    SettingsSectionTitle(stringResource(R.string.settings_system_albums))
    SettingsSwitchRow(
        label = stringResource(R.string.albums_recently_added),
        checked = appSettings.showRecentlyAddedAlbum,
        onCheckedChange = appSettingsViewModel::setRecentlyAddedAlbumVisible,
    )
    SettingsSwitchRow(
        label = stringResource(R.string.albums_recently_used),
        checked = appSettings.showRecentlyUsedAlbum,
        onCheckedChange = appSettingsViewModel::setRecentlyUsedAlbumVisible,
    )
    SettingsSectionDivider()
    SettingsSectionTitle(stringResource(R.string.search_title))
    SettingsSwitchRow(
        label = stringResource(R.string.settings_search_as_you_type),
        checked = appSettings.searchAsYouType,
        onCheckedChange = appSettingsViewModel::setSearchAsYouType,
    )
    SettingsDescription(
        stringResource(R.string.settings_search_as_you_type_description),
        modifier = Modifier.padding(top = AppSpacing.caption),
    )
    SearchHistorySettings()
}

@Composable
private fun SearchHistorySettings(viewModel: SearchHistoryViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    AnimatedExpander(state.historyError) {
        Text(stringResource(R.string.search_history_error), color = MaterialTheme.colorScheme.error)
    }
    val history = state.history
    SettingsSwitchRow(
        label = stringResource(R.string.search_history_enabled),
        checked = history?.enabled,
        onCheckedChange = viewModel::setHistoryEnabled,
    )
    OutlinedButton(
        onClick = { confirmClear = true },
        enabled = !history?.queries.isNullOrEmpty(),
        modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.element),
    ) {
        ButtonLabel(stringResource(R.string.search_history_clear))
    }
    if (confirmClear) {
        ConfirmationDialog(
            title = R.string.search_history_clear,
            message = R.string.search_history_confirm,
            confirmLabel = R.string.dialog_clear,
            onConfirm = {
                confirmClear = false
                viewModel.clearHistory()
            },
            onDismiss = { confirmClear = false },
        )
    }
}

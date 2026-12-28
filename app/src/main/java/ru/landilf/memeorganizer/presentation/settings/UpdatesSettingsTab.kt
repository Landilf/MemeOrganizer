package ru.landilf.memeorganizer.presentation.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.settings.AppSettings
import ru.landilf.memeorganizer.domain.model.settings.UpdateCheckPeriod
import ru.landilf.memeorganizer.presentation.common.AppLinearProgressIndicator as LinearProgressIndicator
import ru.landilf.memeorganizer.presentation.common.ButtonLabel
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

@Composable
internal fun UpdatesSettingsTab(
    appSettings: AppSettings,
    appSettingsViewModel: AppSettingsViewModel,
    appUpdateState: AppUpdateUiState,
    modelUpdateState: ModelUpdateUiState,
    modelStatus: ModelStatus,
    onCheckApp: () -> Unit,
    onCheckModel: () -> Unit,
    onPickModel: () -> Unit,
) {
    SettingsSectionTitle(stringResource(R.string.settings_app_updates))
    SettingsSwitchRow(
        label = stringResource(R.string.settings_automatic_update_checks),
        checked = appSettings.automaticUpdateChecksEnabled,
        onCheckedChange = appSettingsViewModel::setAutomaticUpdateChecksEnabled,
    )
    SettingsDescription(
        stringResource(R.string.settings_automatic_update_checks_description),
        modifier = Modifier.padding(top = AppSpacing.caption),
    )
    SettingsSubsectionTitle(
        stringResource(R.string.settings_update_check_period),
        modifier = Modifier.padding(top = AppSpacing.section),
    )
    if (!appSettings.automaticUpdateChecksEnabled) {
        SettingsCaption(
            stringResource(R.string.settings_update_period_hint),
            Modifier.padding(top = AppSpacing.caption),
        )
    }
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
        onClick = onCheckApp,
        enabled =
            !appUpdateState.checking && appUpdateState.downloadProgress == null,
        modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.subsection),
    ) {
        ButtonLabel(stringResource(R.string.settings_app_check_update))
    }
    SettingsSectionDivider()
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
        color =
            when (modelStatus) {
                ModelStatus.InsufficientStorage,
                ModelStatus.Incompatible,
                ModelStatus.Error -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onSurface
            },
    )
    if (
        modelStatus == ModelStatus.Installing ||
            modelStatus == ModelStatus.Checking
    ) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    Button(
        onClick = onPickModel,
        enabled =
            modelStatus != ModelStatus.Installing &&
                modelStatus != ModelStatus.Checking,
        modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.subsection),
    ) {
        ButtonLabel(stringResource(R.string.settings_model_choose))
    }
    OutlinedButton(
        onClick = onCheckModel,
        enabled =
            !modelUpdateState.checking && modelUpdateState.progress == null,
        modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.subsection),
    ) {
        ButtonLabel(
            stringResource(R.string.settings_model_check_update)
        )
    }
}

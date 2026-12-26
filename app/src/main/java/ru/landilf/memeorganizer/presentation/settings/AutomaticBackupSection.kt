package ru.landilf.memeorganizer.presentation.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.DateFormat
import java.util.Date
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.data.backup.ImmediateBackupStatus
import ru.landilf.memeorganizer.domain.model.settings.AutomaticBackupPeriod
import ru.landilf.memeorganizer.presentation.common.AppLinearProgressIndicator
import ru.landilf.memeorganizer.presentation.common.OperationDialog
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

@Composable
fun AutomaticBackupSection(viewModel: AutomaticBackupViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val runStatus by viewModel.runStatus.collectAsStateWithLifecycle()
    var showRunDialog by rememberSaveable { mutableStateOf(false) }
    val directoryPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) viewModel.setDirectory(uri)
        }

    if (showRunDialog) {
        runStatus?.let { status ->
            ImmediateBackupDialog(status, onDismiss = { showRunDialog = false })
        }
    }

    Column {
        SettingsSectionTitle(stringResource(R.string.settings_automatic_backup))
        SettingsDescription(
            stringResource(R.string.settings_automatic_backup_description),
            modifier = Modifier.padding(top = AppSpacing.caption),
        )
        settings.automaticBackupLastSuccessAtMillis?.let { timestamp ->
            SettingsCaption(
                stringResource(
                    R.string.settings_automatic_backup_last_success,
                    DateFormat.getDateTimeInstance().format(Date(timestamp)),
                ),
                modifier = Modifier.padding(top = AppSpacing.element),
            )
        }
        settings.automaticBackupLastError?.let { error ->
            SettingsDescription(
                stringResource(R.string.settings_automatic_backup_last_error, error),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = AppSpacing.element),
            )
        }
        SettingsSwitchRow(
            label = stringResource(R.string.settings_automatic_backup_enabled),
            checked = settings.automaticBackupEnabled,
            onCheckedChange = viewModel::setEnabled,
            modifier = Modifier.padding(top = AppSpacing.subsection),
        )
        OutlinedButton(
            onClick = {
                viewModel.clearNotice()
                directoryPicker.launch(null)
            },
            modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.element),
        ) {
            SettingsButtonLabel(stringResource(R.string.settings_automatic_backup_choose_directory))
        }
        SettingsCaption(
            stringResource(
                R.string.settings_automatic_backup_directory,
                settings.automaticBackupDirectoryName
                    ?: stringResource(R.string.settings_automatic_backup_directory_not_selected),
            ),
            modifier = Modifier.padding(top = AppSpacing.caption),
        )
        notice?.let { value ->
            SettingsDescription(
                stringResource(value.messageRes()),
                color =
                    if (value == AutomaticBackupNotice.DirectoryError) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                modifier = Modifier.padding(top = AppSpacing.element),
            )
        }
        SettingsSubsectionTitle(
            stringResource(R.string.settings_automatic_backup_period),
            modifier = Modifier.padding(top = AppSpacing.section),
        )
        SettingsRadioGroup(
            options = AutomaticBackupPeriod.entries,
            selected = settings.automaticBackupPeriod,
            onSelect = viewModel::setPeriod,
            label = { period -> stringResource(period.labelRes()) },
        )
        if (settings.automaticBackupDirectoryUri != null && !settings.automaticBackupEnabled) {
            SettingsCaption(
                stringResource(R.string.settings_automatic_backup_enable_hint),
                Modifier.padding(top = AppSpacing.subsection),
            )
        }
        Button(
            onClick = {
                viewModel.runNow()
                showRunDialog = true
            },
            enabled =
                settings.automaticBackupEnabled &&
                    settings.automaticBackupDirectoryUri != null &&
                    runStatus?.busy != true,
            modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.element),
        ) {
            SettingsButtonLabel(
                stringResource(
                    if (runStatus?.busy == true) R.string.settings_library_backup_creating
                    else R.string.settings_automatic_backup_run_now
                )
            )
        }
    }
}

@Composable
private fun ImmediateBackupDialog(status: ImmediateBackupStatus, onDismiss: () -> Unit) {
    OperationDialog(
        title = stringResource(R.string.settings_library_backup),
        busy = status.busy,
        onCancel = null,
        onDismiss = onDismiss,
    ) {
        Column {
            SettingsDescription(
                when (status) {
                    ImmediateBackupStatus.Queued ->
                        stringResource(R.string.settings_automatic_backup_queued)
                    ImmediateBackupStatus.Running ->
                        stringResource(R.string.settings_library_backup_creating)
                    is ImmediateBackupStatus.Created ->
                        stringResource(
                            R.string.settings_library_backup_created,
                            status.summary.memeCount,
                            status.summary.albumCount,
                        )
                    ImmediateBackupStatus.Failed ->
                        stringResource(R.string.settings_library_backup_create_error)
                    ImmediateBackupStatus.Cancelled ->
                        stringResource(R.string.settings_automatic_backup_cancelled)
                    ImmediateBackupStatus.Skipped ->
                        stringResource(R.string.settings_automatic_backup_skipped)
                    ImmediateBackupStatus.Unconfirmed ->
                        stringResource(R.string.settings_automatic_backup_unconfirmed)
                }
            )
            if (status.busy) {
                AppLinearProgressIndicator(Modifier.fillMaxWidth().padding(top = AppSpacing.section))
            }
        }
    }
}

private fun AutomaticBackupPeriod.labelRes(): Int =
    when (this) {
        AutomaticBackupPeriod.Every3Days -> R.string.settings_automatic_backup_period_3_days
        AutomaticBackupPeriod.Weekly -> R.string.settings_automatic_backup_period_week
        AutomaticBackupPeriod.Every2Weeks -> R.string.settings_automatic_backup_period_2_weeks
    }

private fun AutomaticBackupNotice.messageRes(): Int =
    when (this) {
        AutomaticBackupNotice.DirectoryRequired ->
            R.string.settings_automatic_backup_directory_required
        AutomaticBackupNotice.DirectorySaved -> R.string.settings_automatic_backup_directory_saved
        AutomaticBackupNotice.DirectoryError -> R.string.settings_automatic_backup_directory_error
    }

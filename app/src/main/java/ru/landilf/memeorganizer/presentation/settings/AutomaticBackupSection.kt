package ru.landilf.memeorganizer.presentation.settings

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.DateFormat
import java.util.Date
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.data.backup.AutomaticBackupStatus
import ru.landilf.memeorganizer.data.backup.ImmediateBackupStatus
import ru.landilf.memeorganizer.domain.model.settings.AppSettings
import ru.landilf.memeorganizer.domain.model.settings.AutomaticBackupPeriod
import ru.landilf.memeorganizer.domain.model.settings.BackupMode
import ru.landilf.memeorganizer.domain.model.settings.DEFAULT_BACKUP_LOCATION
import ru.landilf.memeorganizer.domain.model.settings.DEFAULT_BACKUP_PATH
import ru.landilf.memeorganizer.presentation.common.AnimatedExpander
import ru.landilf.memeorganizer.presentation.common.AnimatedSection
import ru.landilf.memeorganizer.presentation.common.AppLinearProgressIndicator
import ru.landilf.memeorganizer.presentation.common.ButtonLabel
import ru.landilf.memeorganizer.presentation.common.OperationDialog
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

@Composable
internal fun FirstBackupSetup(viewModel: AutomaticBackupViewModel = hiltViewModel()) {
    val automaticFolder = Build.VERSION.SDK_INT >= 29
    val saving by viewModel.saving.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) viewModel.setDirectory(uri, setup = true)
        }
    AlertDialog(
        onDismissRequest = { if (!saving) viewModel.setMode(BackupMode.Manual) },
        title = { Text(stringResource(R.string.settings_automatic_backup)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SettingsDescription(
                    stringResource(
                        if (automaticFolder) R.string.backup_setup_default
                        else R.string.backup_setup_message
                    )
                )
                SettingsCaption(
                    stringResource(R.string.backup_setup_later),
                    Modifier.padding(top = AppSpacing.element),
                )
                AnimatedSection {
                    if (saving) AppLinearProgressIndicator(Modifier.fillMaxWidth())
                    if (notice == AutomaticBackupNotice.DirectoryError) {
                        SettingsDescription(
                            stringResource(R.string.settings_automatic_backup_directory_error),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving,
                onClick = {
                    if (automaticFolder) viewModel.setMode(BackupMode.Changes)
                    else picker.launch(initialDocumentsFolder())
                },
            ) {
                ButtonLabel(
                    stringResource(
                        if (automaticFolder) R.string.backup_enable
                        else R.string.settings_automatic_backup_choose_directory
                    )
                )
            }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = { viewModel.setMode(BackupMode.Manual) }) {
                ButtonLabel(stringResource(R.string.backup_setup_skip))
            }
        },
    )
}

@Composable
internal fun AutomaticBackupSection(
    viewModel: AutomaticBackupViewModel,
    settings: AppSettings,
    automaticStatus: AutomaticBackupStatus?,
) {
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
        AnimatedSection {
            automaticStatus?.let { status ->
                val label =
                    when (status) {
                        AutomaticBackupStatus.Waiting -> R.string.settings_automatic_backup_queued
                        AutomaticBackupStatus.Running -> R.string.settings_library_backup_creating
                        AutomaticBackupStatus.Retrying -> R.string.backup_retrying
                        AutomaticBackupStatus.Scheduled -> R.string.backup_waiting_schedule
                    }
                SettingsCaption(
                    stringResource(label),
                    modifier = Modifier.padding(top = AppSpacing.element),
                )
            }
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
        }
        SettingsRadioGroup(
            options = BackupMode.entries,
            selected = settings.backupMode,
            onSelect = viewModel::setMode,
            label = { mode ->
                stringResource(
                    when (mode) {
                        BackupMode.Manual -> R.string.backup_manual
                        BackupMode.Changes -> R.string.backup_changes
                        BackupMode.Scheduled -> R.string.backup_scheduled
                    }
                )
            },
        )
        SettingsSubsectionTitle(
            stringResource(R.string.backup_copies),
            modifier = Modifier.padding(top = AppSpacing.element),
        )
        SettingsRadioGroup(
            options = listOf(1, 2, 3),
            selected = settings.backupCopies,
            onSelect = viewModel::setCopies,
            label = { it.toString() },
        )
        AnimatedExpander(settings.backupMode == BackupMode.Changes) {
            SettingsCaption(stringResource(R.string.backup_delay))
        }
        AnimatedSection {
            if (
                Build.VERSION.SDK_INT >= 29 &&
                    settings.automaticBackupDirectoryUri != DEFAULT_BACKUP_LOCATION
            ) {
                OutlinedButton(
                    onClick = viewModel::useDefaultFolder,
                    modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.subsection),
                ) {
                    ButtonLabel(stringResource(R.string.backup_default_folder, DEFAULT_BACKUP_PATH))
                }
            }
        }
        OutlinedButton(
            onClick = {
                viewModel.clearNotice()
                directoryPicker.launch(initialDocumentsFolder())
            },
            modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.element),
        ) {
            ButtonLabel(stringResource(R.string.settings_automatic_backup_choose_directory))
        }
        OpenFolderButton(settings.automaticBackupDirectoryUri)
        AnimatedSection {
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
            if (settings.backupMode == BackupMode.Scheduled) {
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
            }
        }
        Button(
            onClick = {
                viewModel.runNow()
                showRunDialog = true
            },
            enabled = settings.automaticBackupDirectoryUri != null && runStatus?.busy != true,
            modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.element),
        ) {
            ButtonLabel(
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
                AppLinearProgressIndicator(
                    Modifier.fillMaxWidth().padding(top = AppSpacing.section)
                )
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

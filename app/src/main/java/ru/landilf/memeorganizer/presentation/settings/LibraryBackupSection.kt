package ru.landilf.memeorganizer.presentation.settings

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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.presentation.common.AnimatedSection
import ru.landilf.memeorganizer.presentation.common.AppLinearProgressIndicator as LinearProgressIndicator
import ru.landilf.memeorganizer.presentation.common.ButtonLabel
import ru.landilf.memeorganizer.presentation.common.ConfirmationDialog
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

@Composable
fun LibraryBackupSection(viewModel: LibraryBackupViewModel) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    val safety by viewModel.safety.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var preparingFolder by remember { mutableStateOf(false) }
    val manualFileName = stringResource(R.string.settings_library_backup_manual_filename)
    val createLauncher =
        rememberLauncherForActivityResult(CreateLibraryBackup) { destination ->
            if (destination != null) viewModel.create(destination)
        }
    val restoreLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { source ->
            if (source != null) viewModel.preview(source)
        }

    val selected = status as? LibraryBackupStatus.Preview
    if (selected != null) {
        var replace by remember(selected) { mutableStateOf(false) }
        val info = selected.info
        if (replace)
            ConfirmationDialog(
                title = R.string.settings_restore_library_title,
                message = R.string.settings_restore_library_confirmation,
                confirmLabel = R.string.backup_replace,
                onConfirm = { viewModel.restore(selected, false) },
                onDismiss = { replace = false },
            )
        else
            AlertDialog(
                onDismissRequest = viewModel::clearStatus,
                title = { Text(stringResource(R.string.restore_preview_title)) },
                text = {
                    val date =
                        if (info.createdAt > 0) {
                            java.text.DateFormat.getDateTimeInstance()
                                .format(java.util.Date(info.createdAt)) + "\n"
                        } else ""
                    val repair =
                        if (info.repairable > 0) {
                            "\n\n" +
                                stringResource(R.string.restore_preview_repair, info.repairable)
                        } else ""
                    Text(
                        date +
                            stringResource(
                                R.string.restore_preview,
                                info.archive.memeCount,
                                info.archive.albumCount,
                                info.current.memeCount,
                                info.current.albumCount,
                                info.trash,
                                info.missing,
                            ) +
                            repair,
                        Modifier.verticalScroll(rememberScrollState()),
                    )
                },
                confirmButton = {
                    val label =
                        when {
                            info.repairable == 0 -> R.string.backup_merge
                            info.missing == 0 -> R.string.backup_repair
                            else -> R.string.backup_merge_repair
                        }
                    TextButton(
                        enabled = info.missing > 0 || info.repairable > 0,
                        onClick = { viewModel.restore(selected, true) },
                    ) {
                        ButtonLabel(stringResource(label))
                    }
                },
                dismissButton = {
                    TextButton(onClick = viewModel::clearStatus) {
                        ButtonLabel(stringResource(R.string.cancel_button))
                    }
                    if (
                        info.archive.memeCount > 0 &&
                            info.repairable == 0 &&
                            selected.source != safety
                    ) {
                        TextButton(onClick = { replace = true }) {
                            ButtonLabel(
                                stringResource(R.string.backup_replace),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                },
            )
    }

    Column {
        SettingsSectionTitle(stringResource(R.string.settings_library_backup))
        SettingsDescription(
            stringResource(R.string.settings_library_backup_description),
            modifier = Modifier.padding(top = AppSpacing.caption),
        )
        Button(
            onClick = {
                if (preparingFolder) return@Button
                preparingFolder = true
                viewModel.clearStatus()
                scope.launch {
                    try {
                        viewModel.prepareManualBackupFolder()
                        createLauncher.launch(manualFileName)
                    } finally {
                        preparingFolder = false
                    }
                }
            },
            enabled = !preparingFolder && !status.isBusy(),
            modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.subsection),
        ) {
            ButtonLabel(stringResource(R.string.settings_create_library_backup))
        }
        OutlinedButton(
            onClick = {
                viewModel.clearStatus()
                restoreLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
            },
            enabled = !preparingFolder && !status.isBusy(),
            modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.element),
        ) {
            ButtonLabel(stringResource(R.string.settings_restore_library))
        }
        AnimatedSection {
            safety?.let { uri ->
                OutlinedButton(
                    onClick = { viewModel.preview(uri) },
                    enabled = !preparingFolder && !status.isBusy(),
                    modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.element),
                ) {
                    ButtonLabel(stringResource(R.string.backup_safety))
                }
            }
            when (val current = status) {
                is LibraryBackupStatus.Preview -> Unit
                LibraryBackupStatus.Inspecting -> BackupProgress(R.string.backup_inspecting)
                LibraryBackupStatus.Creating ->
                    BackupProgress(R.string.settings_library_backup_creating)
                LibraryBackupStatus.Restoring ->
                    BackupProgress(R.string.settings_library_backup_restoring)
                is LibraryBackupStatus.CreateSuccess ->
                    SettingsDescription(
                        stringResource(
                            R.string.settings_library_backup_created,
                            current.summary.memeCount,
                            current.summary.albumCount,
                        ),
                        modifier = Modifier.padding(top = AppSpacing.subsection),
                    )

                is LibraryBackupStatus.RestoreSuccess -> {
                    val summary = current.summary
                    if (summary.repaired > 0) {
                        SettingsDescription(
                            stringResource(R.string.backup_repaired, summary.repaired),
                            modifier = Modifier.padding(top = AppSpacing.subsection),
                        )
                    }
                    if (summary.memeCount > 0 || summary.repaired == 0) {
                        SettingsDescription(
                            stringResource(
                                if (current.merge) R.string.backup_merged
                                else R.string.settings_library_backup_restored,
                                summary.memeCount,
                                summary.albumCount,
                            ),
                            modifier = Modifier.padding(top = AppSpacing.subsection),
                        )
                    }
                }

                LibraryBackupStatus.CreateError ->
                    SettingsDescription(
                        stringResource(R.string.settings_library_backup_create_error),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = AppSpacing.subsection),
                    )

                LibraryBackupStatus.RestoreError ->
                    SettingsDescription(
                        stringResource(R.string.settings_library_backup_restore_error),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = AppSpacing.subsection),
                    )

                LibraryBackupStatus.Idle -> Unit
            }
        }
    }
}

@Composable
private fun BackupProgress(textRes: Int) {
    SettingsDescription(
        stringResource(textRes),
        modifier = Modifier.padding(top = AppSpacing.subsection),
    )
    LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = AppSpacing.element))
}

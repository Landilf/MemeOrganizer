package ru.landilf.memeorganizer.presentation.settings

import android.net.Uri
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.presentation.common.AppLinearProgressIndicator as LinearProgressIndicator
import ru.landilf.memeorganizer.presentation.common.ConfirmationDialog
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

@Composable
fun LibraryBackupSection(viewModel: LibraryBackupViewModel) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    var restoreSource by remember { mutableStateOf<Uri?>(null) }
    val createLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/zip")
        ) { destination ->
            if (destination != null) viewModel.create(destination)
        }
    val restoreLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { source ->
            if (source != null) restoreSource = source
        }

    if (restoreSource != null) {
        ConfirmationDialog(
            title = R.string.settings_restore_library_title,
            message = R.string.settings_restore_library_confirmation,
            confirmLabel = R.string.dialog_restore,
            onConfirm = {
                restoreSource?.let { source ->
                    restoreSource = null
                    viewModel.restore(source)
                }
            },
            onDismiss = { restoreSource = null },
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
                viewModel.clearStatus()
                createLauncher.launch("meme-organizer-library-backup.zip")
            },
            enabled = !status.isBusy(),
            modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.subsection),
        ) {
            SettingsButtonLabel(stringResource(R.string.settings_create_library_backup))
        }
        OutlinedButton(
            onClick = {
                viewModel.clearStatus()
                restoreLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
            },
            enabled = !status.isBusy(),
            modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.element),
        ) {
            SettingsButtonLabel(stringResource(R.string.settings_restore_library))
        }
        when (val current = status) {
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

            is LibraryBackupStatus.RestoreSuccess ->
                SettingsDescription(
                    stringResource(
                        R.string.settings_library_backup_restored,
                        current.summary.memeCount,
                        current.summary.albumCount,
                    ),
                    modifier = Modifier.padding(top = AppSpacing.subsection),
                )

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

@Composable
private fun BackupProgress(textRes: Int) {
    SettingsDescription(
        stringResource(textRes),
        modifier = Modifier.padding(top = AppSpacing.subsection),
    )
    LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = AppSpacing.element))
}

package ru.landilf.memeorganizer.presentation.settings

import android.net.Uri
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
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.settings.DEFAULT_LOG_PATH
import ru.landilf.memeorganizer.presentation.common.ButtonLabel
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

@Composable
internal fun LogExportActions(
    folderName: String?,
    folderUri: String?,
    includeMedia: Boolean,
    enabled: Boolean,
    onChooseFolder: (Uri?, Boolean?) -> Unit,
    onExport: (Boolean) -> Unit,
) {
    var showChooser by rememberSaveable { mutableStateOf(false) }
    var pendingExport by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) onChooseFolder(uri, pendingExport)
            pendingExport = null
        }

    fun choose(export: Boolean?) {
        pendingExport = export
        if (Build.VERSION.SDK_INT >= 29) showChooser = true
        else picker.launch(initialDocumentsFolder())
    }

    SettingsCaption(
        stringResource(
            R.string.settings_automatic_backup_directory,
            folderName ?: stringResource(R.string.settings_automatic_backup_directory_not_selected),
        ),
        modifier = Modifier.padding(top = AppSpacing.subsection),
    )
    OutlinedButton(
        onClick = { choose(null) },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.element),
    ) {
        ButtonLabel(stringResource(R.string.settings_automatic_backup_choose_directory))
    }
    OpenFolderButton(folderUri, enabled)
    Button(
        onClick = { if (folderName == null) choose(includeMedia) else onExport(includeMedia) },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.subsection),
    ) {
        ButtonLabel(stringResource(R.string.developer_export_logs))
    }
    if (showChooser) {
        fun dismiss() {
            showChooser = false
            pendingExport = null
        }
        AlertDialog(
            title = { Text(stringResource(R.string.developer_log_folder)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SettingsDescription(
                        stringResource(
                            if (pendingExport == null) R.string.developer_log_folder_description
                            else R.string.developer_log_folder_export
                        )
                    )
                    Button(
                        onClick = {
                            onChooseFolder(null, pendingExport)
                            dismiss()
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.section),
                    ) {
                        ButtonLabel(
                            stringResource(R.string.backup_default_folder, DEFAULT_LOG_PATH)
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            showChooser = false
                            picker.launch(initialDocumentsFolder())
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.element),
                    ) {
                        ButtonLabel(stringResource(R.string.developer_log_folder_other))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = ::dismiss) {
                    ButtonLabel(stringResource(R.string.cancel_button))
                }
            },
            onDismissRequest = ::dismiss,
        )
    }
}

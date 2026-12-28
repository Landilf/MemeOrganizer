package ru.landilf.memeorganizer.presentation.settings

import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.data.storage.StorageGroup
import ru.landilf.memeorganizer.presentation.common.AppLinearProgressIndicator
import ru.landilf.memeorganizer.presentation.common.ButtonLabel
import ru.landilf.memeorganizer.presentation.common.ConfirmationDialog
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

private val StorageGroup.label: Int
    get() =
        when (this) {
            StorageGroup.Media -> R.string.storage_media
            StorageGroup.Models -> R.string.storage_models
            StorageGroup.Database -> R.string.storage_database
            StorageGroup.Thumbnails -> R.string.storage_thumbnails
            StorageGroup.Playback -> R.string.storage_playback
            StorageGroup.Downloads -> R.string.storage_downloads
            StorageGroup.Temporary -> R.string.storage_temp
            StorageGroup.Index -> R.string.storage_index
            StorageGroup.Logs -> R.string.storage_logs
            StorageGroup.Other -> R.string.storage_other
        }

private val StorageGroup.warning: Int?
    get() =
        when (this) {
            StorageGroup.Thumbnails,
            StorageGroup.Playback -> R.string.storage_warn_cache
            StorageGroup.Downloads -> R.string.storage_warn_downloads
            StorageGroup.Temporary -> R.string.storage_warn_temp
            StorageGroup.Index -> R.string.storage_warn_index
            StorageGroup.Logs -> R.string.storage_warn_logs
            else -> null
        }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StorageSection(onModels: () -> Unit, viewModel: StorageViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var pending by rememberSaveable { mutableStateOf<StorageGroup?>(null) }
    LaunchedEffect(viewModel) { viewModel.refresh() }
    val report = state.report
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsSectionTitle(stringResource(R.string.settings_storage))
        TextButton(onClick = { viewModel.refresh() }, enabled = !state.busy) {
            ButtonLabel(stringResource(R.string.storage_refresh))
        }
    }
    if (state.busy) AppLinearProgressIndicator(Modifier.fillMaxWidth())
    state.notice?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismiss,
            text = { Text(stringResource(message)) },
            confirmButton = {
                TextButton(onClick = viewModel::dismiss) {
                    ButtonLabel(stringResource(R.string.ok_button))
                }
            },
        )
    }
    if (report == null) return
    fun size(bytes: Long) = Formatter.formatFileSize(context, bytes)
    Text(size(report.total), style = MaterialTheme.typography.headlineMedium)
    SettingsDescription(stringResource(R.string.storage_free, size(report.available)))
    SettingsCaption(
        stringResource(R.string.storage_scope),
        Modifier.padding(top = AppSpacing.element),
    )
    for (group in StorageGroup.entries) {
        val bytes = report.bytes.getValue(group)
        SettingsInfoRow(
            title = stringResource(group.label),
            value = size(bytes),
            caption =
                if (group == StorageGroup.Database) stringResource(R.string.storage_db_note)
                else null,
        ) {
            if (group.warning != null) {
                TextButton(onClick = { pending = group }, enabled = !state.busy && bytes > 0) {
                    ButtonLabel(stringResource(R.string.storage_clear))
                }
            } else if (group == StorageGroup.Models) {
                TextButton(onClick = onModels) {
                    ButtonLabel(stringResource(R.string.settings_tab_updates))
                }
            }
        }
    }
    pending?.let { group ->
        ConfirmationDialog(
            title = group.label,
            message = requireNotNull(group.warning),
            confirmLabel = R.string.storage_clear,
            onConfirm = {
                pending = null
                viewModel.refresh(group)
            },
            onDismiss = { pending = null },
        )
    }
}

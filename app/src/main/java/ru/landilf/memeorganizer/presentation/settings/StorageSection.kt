package ru.landilf.memeorganizer.presentation.settings

import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
            StorageGroup.SafetyCopy -> R.string.storage_safety
            StorageGroup.Installers -> R.string.storage_installers
            StorageGroup.Service -> R.string.storage_service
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
            StorageGroup.SafetyCopy -> R.string.storage_warn_safety
            StorageGroup.Installers -> R.string.storage_warn_installers
            else -> null
        }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StorageSection(
    active: Boolean,
    installerBusy: Boolean,
    onModels: () -> Unit,
    viewModel: StorageViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showOther by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(viewModel, active) {
        if (active) viewModel.refresh()
    }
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
    SettingsProgress(state.busy)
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
    var pending by remember { mutableStateOf<PendingCleanup?>(null) }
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
                when (group) {
                    StorageGroup.Database -> stringResource(R.string.storage_db_note)
                    StorageGroup.SafetyCopy -> stringResource(R.string.storage_safety_note)
                    StorageGroup.Service -> stringResource(R.string.storage_service_note)
                    else -> null
                },
        ) {
            if (group.warning != null) {
                TextButton(
                    onClick = { pending = PendingCleanup(group, report) },
                    enabled =
                        !state.clearing &&
                            bytes > 0 &&
                            !(group == StorageGroup.Installers && installerBusy),
                ) {
                    ButtonLabel(stringResource(R.string.storage_clear))
                }
            } else if (group == StorageGroup.Other && report.otherFiles.isNotEmpty()) {
                TextButton(onClick = { showOther = true }, enabled = !state.clearing) {
                    ButtonLabel(stringResource(R.string.storage_details))
                }
            } else if (group == StorageGroup.Models) {
                TextButton(onClick = onModels) {
                    ButtonLabel(stringResource(R.string.settings_tab_updates))
                }
            }
        }
    }
    if (showOther) {
        AlertDialog(
            onDismissRequest = { showOther = false },
            title = { Text(stringResource(R.string.storage_other)) },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(AppSpacing.subsection)) {
                    item { SettingsCaption(stringResource(R.string.storage_other_note)) }
                    items(report.otherFiles, key = { it.path }) { file ->
                        Column {
                            Text(file.path, style = MaterialTheme.typography.bodyMedium)
                            SettingsCaption(size(file.bytes))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showOther = false }) {
                    ButtonLabel(stringResource(R.string.ok_button))
                }
            },
        )
    }
    LaunchedEffect(installerBusy) {
        if (installerBusy && pending?.group == StorageGroup.Installers) pending = null
    }
    pending?.let { request ->
        val group = request.group
        ConfirmationDialog(
            title = group.label,
            message = requireNotNull(group.warning),
            confirmLabel =
                if (group == StorageGroup.SafetyCopy) R.string.dialog_delete
                else R.string.storage_clear,
            onConfirm = {
                pending = null
                viewModel.clear(request)
            },
            onDismiss = { pending = null },
        )
    }
}

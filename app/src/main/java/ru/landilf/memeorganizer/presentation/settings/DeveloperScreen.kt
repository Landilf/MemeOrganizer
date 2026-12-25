package ru.landilf.memeorganizer.presentation.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import ru.landilf.memeorganizer.BuildConfig
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.presentation.common.AppLinearProgressIndicator as LinearProgressIndicator
import ru.landilf.memeorganizer.presentation.common.ConfirmationDialog
import ru.landilf.memeorganizer.presentation.common.ErrorDetails
import ru.landilf.memeorganizer.presentation.common.OperationDialog
import ru.landilf.memeorganizer.presentation.common.dialogListMaxHeight
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeveloperScreen(
    viewModel: DeveloperViewModel,
    onDisableDeveloperMode: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val status by viewModel.status.collectAsStateWithLifecycle()
    val testErrorDetails by viewModel.testErrorDetails.collectAsStateWithLifecycle()
    val cancelling by viewModel.cancelling.collectAsStateWithLifecycle()
    val reindexedCount by viewModel.reindexedCount.collectAsStateWithLifecycle()
    val memes by viewModel.memes.collectAsStateWithLifecycle()
    val modelReleaseState by viewModel.modelReleaseState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var parallelism by
        remember(settings.indexingParallelism) {
            mutableFloatStateOf(settings.indexingParallelism.toFloat())
        }
    var videoOcrFpsQuarters by
        remember(settings.videoOcrFpsQuarters) {
            mutableFloatStateOf(settings.videoOcrFpsQuarters.toFloat())
        }
    var includeMedia by rememberSaveable { mutableStateOf(true) }
    var clearConfirmationVisible by rememberSaveable { mutableStateOf(false) }
    var failurePickerVisible by rememberSaveable { mutableStateOf(false) }
    val notificationPermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            viewModel.requestReindexAll()
        }
    val filePicker =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument(
                if (includeMedia) "application/zip" else "application/gzip"
            )
        ) { uri ->
            if (uri != null) viewModel.export(uri, includeMedia)
        }
    DeveloperModelReleaseDialog(
        state = modelReleaseState,
        onDismiss = viewModel::dismissModelReleasePicker,
        onRetry = viewModel::openModelReleasePicker,
        onSelect = viewModel::selectModelRelease,
        onConfirm = viewModel::installSelectedModelRelease,
        onDismissSelection = viewModel::dismissModelReleaseSelection,
        onCancelInstall = viewModel::cancelModelInstall,
    )
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.developer_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            stringResource(R.string.back_button),
                        )
                    }
                },
            )
        }
    ) { padding ->
        if (clearConfirmationVisible) {
            ConfirmationDialog(
                title = R.string.developer_clear_logs_title,
                message = R.string.developer_clear_logs_message,
                confirmLabel = R.string.dialog_clear,
                onConfirm = {
                    clearConfirmationVisible = false
                    viewModel.clearLogs()
                },
                onDismiss = { clearConfirmationVisible = false },
            )
        }
        if (failurePickerVisible) {
            AlertDialog(
                onDismissRequest = { failurePickerVisible = false },
                title = { Text(stringResource(R.string.developer_simulate_failure_title)) },
                text = {
                    if (memes.isEmpty()) {
                        Text(stringResource(R.string.developer_simulate_failure_empty))
                    } else {
                        Column(
                            modifier =
                                Modifier.heightIn(max = dialogListMaxHeight())
                                    .verticalScroll(rememberScrollState())
                        ) {
                            memes.forEach { meme ->
                                TextButton(
                                    onClick = {
                                        failurePickerVisible = false
                                        viewModel.simulateIndexingFailure(meme.id)
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(meme.fileName, modifier = Modifier.fillMaxWidth())
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { failurePickerVisible = false }) {
                        Text(stringResource(R.string.cancel_button))
                    }
                },
            )
        }
        Column(
            Modifier.padding(padding)
                .padding(AppSpacing.screen)
                .verticalScroll(rememberScrollState())
        ) {
            OutlinedButton(
                onClick = onDisableDeveloperMode,
                modifier = Modifier.fillMaxWidth().padding(bottom = AppSpacing.section),
            ) {
                SettingsButtonLabel(stringResource(R.string.developer_mode_disable))
            }
            SettingsSectionTitle(
                stringResource(R.string.developer_indexing_parallelism, parallelism.roundToInt())
            )
            Slider(
                value = parallelism,
                onValueChange = { parallelism = it },
                onValueChangeFinished = {
                    viewModel.setIndexingParallelism(parallelism.roundToInt())
                },
                valueRange = 1f..7f,
                steps = 5,
            )
            SettingsCaption(
                stringResource(R.string.developer_indexing_parallelism_description),
                modifier = Modifier.padding(bottom = AppSpacing.section),
            )
            SettingsSectionTitle(
                stringResource(
                    R.string.developer_video_ocr_fps,
                    videoOcrFpsQuarters.roundToInt() / 4f,
                )
            )
            Slider(
                value = videoOcrFpsQuarters,
                onValueChange = { videoOcrFpsQuarters = it },
                onValueChangeFinished = {
                    viewModel.setVideoOcrFpsQuarters(videoOcrFpsQuarters.roundToInt())
                },
                valueRange = 1f..10f,
                steps = 8,
            )
            SettingsCaption(
                stringResource(R.string.developer_video_ocr_fps_description),
                modifier = Modifier.padding(bottom = AppSpacing.section),
            )
            SettingsDescription(stringResource(R.string.developer_logs_description))
            androidx.compose.foundation.layout.Row(
                Modifier.padding(top = AppSpacing.section),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                Checkbox(checked = includeMedia, onCheckedChange = { includeMedia = it })
                Text(
                    stringResource(R.string.developer_include_media),
                    modifier = Modifier.padding(start = AppSpacing.element),
                )
            }
            if (includeMedia)
                SettingsCaption(stringResource(R.string.developer_include_media_warning))
            Button(
                onClick = {
                    viewModel.clearStatus()
                    filePicker.launch(
                        if (includeMedia) {
                            "meme-organizer-full-debug.zip"
                        } else {
                            "meme-organizer-events.jsonl.gz"
                        }
                    )
                },
                enabled = !status.isBusy(),
                modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.section),
            ) {
                SettingsButtonLabel(stringResource(R.string.developer_export_logs))
            }
            OutlinedButton(
                onClick = { clearConfirmationVisible = true },
                enabled = !status.isBusy(),
                modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.subsection),
            ) {
                SettingsButtonLabel(stringResource(R.string.developer_clear_logs))
            }
            OutlinedButton(
                onClick = {
                    if (
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS,
                            ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notificationPermissionLauncher.launch(
                            Manifest.permission.POST_NOTIFICATIONS
                        )
                    } else {
                        viewModel.requestReindexAll()
                    }
                },
                enabled = !status.isBusy(),
                modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.subsection),
            ) {
                SettingsButtonLabel(stringResource(R.string.developer_reindex_all))
            }
            OutlinedButton(
                onClick = viewModel::runFusionSmokeTest,
                enabled = !status.isBusy(),
                modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.subsection),
            ) {
                SettingsButtonLabel(stringResource(R.string.developer_fusion_smoke_test))
            }
            OutlinedButton(
                onClick = viewModel::runOcrSmokeTest,
                enabled = !status.isBusy(),
                modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.subsection),
            ) {
                SettingsButtonLabel(stringResource(R.string.developer_ocr_smoke_test))
            }
            OutlinedButton(
                onClick = viewModel::runAsrSmokeTest,
                enabled = !status.isBusy(),
                modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.subsection),
            ) {
                SettingsButtonLabel(stringResource(R.string.developer_asr_smoke_test))
            }
            OutlinedButton(
                onClick = viewModel::openModelReleasePicker,
                enabled = !status.isBusy() && modelReleaseState.progress == null,
                modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.subsection),
            ) {
                SettingsButtonLabel(stringResource(R.string.developer_model_release_picker))
            }
            if (BuildConfig.DEBUG) {
                OutlinedButton(
                    onClick = { failurePickerVisible = true },
                    enabled = !status.isBusy() && memes.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.subsection),
                ) {
                    SettingsButtonLabel(stringResource(R.string.developer_simulate_failure))
                }
            }
            if (status != DebugExportStatus.Idle) {
                OperationDialog(
                    title = stringResource(R.string.developer_operation_title),
                    busy = status.isBusy(),
                    cancelling = cancelling,
                    onCancel = viewModel::cancelOperation,
                    onDismiss = viewModel::clearStatus,
                    content = {
                        Column {
                            if (cancelling) Text(stringResource(R.string.operation_cancelling))
                            else {
                                when (status) {
                                    DebugExportStatus.Exporting ->
                                        DeveloperProgress(R.string.developer_export_in_progress)
                                    DebugExportStatus.Clearing ->
                                        DeveloperProgress(R.string.developer_clear_logs_in_progress)

                                    DebugExportStatus.Reindexing ->
                                        DeveloperProgress(R.string.developer_reindexing)

                                    DebugExportStatus.TestingFusion ->
                                        DeveloperProgress(R.string.developer_fusion_smoke_testing)

                                    DebugExportStatus.TestingOcr ->
                                        DeveloperProgress(R.string.developer_ocr_smoke_testing)

                                    DebugExportStatus.TestingAsr ->
                                        DeveloperProgress(R.string.developer_asr_smoke_testing)

                                    DebugExportStatus.SimulatingIndexingFailure ->
                                        DeveloperProgress(
                                            R.string.developer_simulate_failure_running
                                        )

                                    DebugExportStatus.ExportSuccess ->
                                        Text(
                                            stringResource(R.string.developer_export_success),
                                            Modifier.padding(top = AppSpacing.section),
                                        )

                                    DebugExportStatus.ExportError ->
                                        Text(
                                            stringResource(R.string.developer_export_error),
                                            Modifier.padding(top = AppSpacing.section),
                                        )

                                    DebugExportStatus.ExportCleanupError ->
                                        Text(
                                            stringResource(R.string.developer_export_cleanup_error),
                                            Modifier.padding(top = AppSpacing.section),
                                        )

                                    DebugExportStatus.ClearSuccess ->
                                        Text(
                                            stringResource(R.string.developer_clear_logs_success),
                                            Modifier.padding(top = AppSpacing.section),
                                        )

                                    DebugExportStatus.ClearError ->
                                        Text(
                                            stringResource(R.string.developer_clear_logs_error),
                                            Modifier.padding(top = AppSpacing.section),
                                        )

                                    DebugExportStatus.ReindexSuccess ->
                                        Text(
                                            stringResource(
                                                R.string.developer_reindex_success,
                                                reindexedCount,
                                            ),
                                            Modifier.padding(top = AppSpacing.section),
                                        )

                                    DebugExportStatus.ReindexModelUnavailable ->
                                        Text(
                                            stringResource(
                                                R.string.developer_reindex_model_unavailable
                                            ),
                                            Modifier.padding(top = AppSpacing.section),
                                        )

                                    DebugExportStatus.ReindexError ->
                                        Text(
                                            stringResource(R.string.developer_reindex_error),
                                            Modifier.padding(top = AppSpacing.section),
                                        )

                                    DebugExportStatus.FusionTestSuccess ->
                                        Text(
                                            stringResource(R.string.developer_fusion_smoke_success),
                                            Modifier.padding(top = AppSpacing.section),
                                        )

                                    DebugExportStatus.FusionTestUnavailable ->
                                        Text(
                                            stringResource(
                                                R.string.developer_fusion_smoke_unavailable
                                            ),
                                            Modifier.padding(top = AppSpacing.section),
                                        )

                                    DebugExportStatus.FusionTestError ->
                                        Text(
                                            stringResource(R.string.developer_fusion_smoke_error),
                                            Modifier.padding(top = AppSpacing.section),
                                        )

                                    DebugExportStatus.OcrTestSuccess ->
                                        Text(
                                            stringResource(R.string.developer_ocr_smoke_success),
                                            Modifier.padding(top = AppSpacing.section),
                                        )
                                    DebugExportStatus.OcrTestUnavailable ->
                                        Text(
                                            stringResource(
                                                R.string.developer_ocr_smoke_unavailable
                                            ),
                                            Modifier.padding(top = AppSpacing.section),
                                        )
                                    DebugExportStatus.OcrTestError ->
                                        Text(
                                            stringResource(R.string.developer_ocr_smoke_error),
                                            Modifier.padding(top = AppSpacing.section),
                                        )

                                    DebugExportStatus.AsrTestSuccess ->
                                        Text(
                                            stringResource(R.string.developer_asr_smoke_success),
                                            Modifier.padding(top = AppSpacing.section),
                                        )

                                    DebugExportStatus.AsrTestUnavailable ->
                                        Text(
                                            stringResource(
                                                R.string.developer_asr_smoke_unavailable
                                            ),
                                            Modifier.padding(top = AppSpacing.section),
                                        )

                                    DebugExportStatus.AsrTestError ->
                                        Text(
                                            stringResource(R.string.developer_asr_smoke_error),
                                            Modifier.padding(top = AppSpacing.section),
                                        )

                                    DebugExportStatus.SimulatedIndexingFailure ->
                                        Text(
                                            stringResource(
                                                R.string.developer_simulate_failure_success
                                            ),
                                            Modifier.padding(top = AppSpacing.section),
                                        )

                                    DebugExportStatus.SimulatedIndexingFailureError ->
                                        Text(
                                            stringResource(
                                                R.string.developer_simulate_failure_error
                                            ),
                                            Modifier.padding(top = AppSpacing.section),
                                        )

                                    DebugExportStatus.Idle -> Unit
                                }
                                if (
                                    testErrorDetails != null &&
                                        status in
                                            setOf(
                                                DebugExportStatus.FusionTestError,
                                                DebugExportStatus.OcrTestError,
                                                DebugExportStatus.AsrTestError,
                                            )
                                ) {
                                    ErrorDetails(testErrorDetails.orEmpty())
                                }
                            }
                        }
                    },
                )
            }
            if (
                !modelReleaseState.visible &&
                    modelReleaseState.notice != DeveloperModelReleaseNotice.None
            ) {
                AlertDialog(
                    onDismissRequest = viewModel::dismissModelReleasePicker,
                    title = { Text(stringResource(R.string.developer_model_release_picker_title)) },
                    text = {
                        Column {
                            when (modelReleaseState.notice) {
                                DeveloperModelReleaseNotice.Installed ->
                                    Text(
                                        stringResource(
                                            R.string.developer_model_release_installed_success
                                        ),
                                        Modifier.padding(top = AppSpacing.section),
                                    )

                                DeveloperModelReleaseNotice.Offline ->
                                    Text(
                                        stringResource(R.string.settings_model_update_offline),
                                        Modifier.padding(top = AppSpacing.section),
                                    )
                                DeveloperModelReleaseNotice.RateLimited ->
                                    Text(
                                        stringResource(R.string.settings_update_rate_limited),
                                        color = MaterialTheme.colorScheme.error,
                                    )

                                DeveloperModelReleaseNotice.InsufficientStorage ->
                                    Text(
                                        stringResource(R.string.settings_model_storage_error),
                                        Modifier.padding(top = AppSpacing.section),
                                    )

                                DeveloperModelReleaseNotice.Incompatible ->
                                    Text(
                                        stringResource(R.string.settings_model_incompatible),
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                DeveloperModelReleaseNotice.CompatibilityUnknown ->
                                    Text(
                                        stringResource(
                                            R.string.developer_model_release_compatibility_unknown
                                        ),
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                DeveloperModelReleaseNotice.NetworkError ->
                                    Text(stringResource(R.string.model_download_network_error))
                                DeveloperModelReleaseNotice.HttpError ->
                                    Text(
                                        if (modelReleaseState.httpStatus != null)
                                            stringResource(
                                                R.string.model_download_http_error,
                                                modelReleaseState.httpStatus!!,
                                            )
                                        else stringResource(R.string.developer_model_release_error)
                                    )
                                DeveloperModelReleaseNotice.Error ->
                                    Text(
                                        stringResource(R.string.developer_model_release_error),
                                        Modifier.padding(top = AppSpacing.section),
                                    )

                                DeveloperModelReleaseNotice.None -> Unit
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = viewModel::dismissModelReleasePicker) {
                            Text(stringResource(R.string.ok_button))
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun DeveloperProgress(@StringRes messageRes: Int) {
    Text(stringResource(messageRes), Modifier.padding(top = AppSpacing.section))
    LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = AppSpacing.element))
}

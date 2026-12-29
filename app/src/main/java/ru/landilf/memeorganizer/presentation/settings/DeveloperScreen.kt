package ru.landilf.memeorganizer.presentation.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import ru.landilf.memeorganizer.BuildConfig
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.settings.AppSettings
import ru.landilf.memeorganizer.presentation.common.AnimatedExpander
import ru.landilf.memeorganizer.presentation.common.BackButton
import ru.landilf.memeorganizer.presentation.common.ButtonLabel
import ru.landilf.memeorganizer.presentation.common.dialogListMaxHeight
import ru.landilf.memeorganizer.presentation.theme.AppSpacing
import ru.landilf.memeorganizer.presentation.theme.appTopBarColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeveloperScreen(
    settings: AppSettings,
    viewModel: DeveloperViewModel,
    onDisableDeveloperMode: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val status by viewModel.status.collectAsStateWithLifecycle()
    val memes = viewModel.memes.collectAsStateWithLifecycle().value
    val modelReleaseState by viewModel.models.modelReleaseState.collectAsStateWithLifecycle()
    val parallelism =
        remember(settings.indexingParallelism) {
            SliderState(settings.indexingParallelism.toFloat(), steps = 5, trackRange = 1f..7f)
        }
    val videoOcrFpsQuarters =
        remember(settings.videoOcrFpsQuarters) {
            SliderState(settings.videoOcrFpsQuarters.toFloat(), steps = 8, trackRange = 1f..10f)
        }
    var includeMedia by rememberSaveable { mutableStateOf(true) }
    var failurePickerVisible by rememberSaveable { mutableStateOf(false) }
    val notificationPermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            viewModel.requestReindexAll()
        }
    DeveloperModelReleaseDialog(
        state = modelReleaseState,
        onDismiss = viewModel.models::dismissModelReleasePicker,
        onRetry = viewModel.models::openModelReleasePicker,
        onSelect = viewModel.models::selectModelRelease,
        onConfirm = viewModel.models::installSelectedModelRelease,
        onDismissSelection = viewModel.models::dismissModelReleaseSelection,
        onCancelInstall = viewModel.models::cancelModelInstall,
    )
    Scaffold(
        topBar = {
            TopAppBar(
                colors = appTopBarColors(),
                title = { Text(stringResource(R.string.developer_title)) },
                navigationIcon = { BackButton(onBack) },
            )
        }
    ) { padding ->
        if (failurePickerVisible && memes != null) {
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
                        ButtonLabel(stringResource(R.string.cancel_button))
                    }
                },
            )
        }
        Column(
            Modifier.padding(padding)
                .padding(AppSpacing.screen)
                .verticalScroll(rememberScrollState())
        ) {
            SettingsSectionTitle(stringResource(R.string.developer_section_indexing))
            SettingsSubsectionTitle(
                stringResource(
                    R.string.developer_indexing_parallelism,
                    parallelism.value.roundToInt(),
                ),
                modifier = Modifier.padding(top = AppSpacing.subsection),
            )
            Slider(
                state = parallelism,
                onValueChange = { parallelism.value = it },
                onValueChangeFinished = {
                    viewModel.setIndexingParallelism(parallelism.value.roundToInt())
                },
            )
            SettingsCaption(
                stringResource(R.string.developer_indexing_parallelism_description),
                modifier = Modifier.padding(bottom = AppSpacing.section),
            )
            SettingsSubsectionTitle(
                stringResource(
                    R.string.developer_video_ocr_fps,
                    videoOcrFpsQuarters.value.roundToInt() / 4f,
                )
            )
            Slider(
                state = videoOcrFpsQuarters,
                onValueChange = { videoOcrFpsQuarters.value = it },
                onValueChangeFinished = {
                    viewModel.setVideoOcrFpsQuarters(videoOcrFpsQuarters.value.roundToInt())
                },
            )
            SettingsCaption(stringResource(R.string.developer_video_ocr_fps_description))
            SettingsSectionDivider()
            SettingsSectionTitle(stringResource(R.string.developer_section_logs))
            SettingsDescription(
                stringResource(R.string.developer_logs_description),
                modifier = Modifier.padding(top = AppSpacing.caption),
            )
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
            AnimatedExpander(includeMedia) {
                SettingsCaption(stringResource(R.string.developer_include_media_warning))
            }
            LogExportActions(
                folderName = settings.logDirectoryName,
                folderUri = settings.logDirectoryUri,
                includeMedia = includeMedia,
                enabled = !status.isBusy(),
                onChooseFolder = viewModel::chooseLogFolder,
                onExport = { viewModel.export(it, settings) },
            )
            SettingsSectionDivider()
            SettingsSectionTitle(stringResource(R.string.developer_section_library_models))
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
                ButtonLabel(stringResource(R.string.developer_reindex_all))
            }
            OutlinedButton(
                onClick = viewModel.models::openModelReleasePicker,
                enabled = !status.isBusy() && modelReleaseState.progress == null,
                modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.subsection),
            ) {
                ButtonLabel(stringResource(R.string.developer_model_release_picker))
            }
            SettingsSectionDivider()
            SettingsSectionTitle(stringResource(R.string.developer_section_diagnostics))
            OutlinedButton(
                onClick = viewModel::runFusionSmokeTest,
                enabled = !status.isBusy(),
                modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.subsection),
            ) {
                ButtonLabel(stringResource(R.string.developer_fusion_smoke_test))
            }
            OutlinedButton(
                onClick = viewModel::runOcrSmokeTest,
                enabled = !status.isBusy(),
                modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.subsection),
            ) {
                ButtonLabel(stringResource(R.string.developer_ocr_smoke_test))
            }
            OutlinedButton(
                onClick = viewModel::runAsrSmokeTest,
                enabled = !status.isBusy(),
                modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.subsection),
            ) {
                ButtonLabel(stringResource(R.string.developer_asr_smoke_test))
            }
            if (BuildConfig.DEBUG) {
                OutlinedButton(
                    onClick = { failurePickerVisible = true },
                    enabled = !status.isBusy() && !memes.isNullOrEmpty(),
                    modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.subsection),
                ) {
                    ButtonLabel(stringResource(R.string.developer_simulate_failure))
                }
                if (memes?.isEmpty() == true) {
                    SettingsCaption(
                        stringResource(R.string.developer_simulate_failure_hint),
                        Modifier.padding(top = AppSpacing.caption),
                    )
                }
            }
            SettingsSectionDivider()
            OutlinedButton(onClick = onDisableDeveloperMode, modifier = Modifier.fillMaxWidth()) {
                ButtonLabel(stringResource(R.string.developer_mode_disable))
            }
            DeveloperOperationDialog(viewModel, status)
            if (
                !modelReleaseState.visible &&
                    modelReleaseState.notice == ModelUpdateNotice.Installed
            ) {
                AlertDialog(
                    onDismissRequest = viewModel.models::dismissModelReleasePicker,
                    title = { Text(stringResource(R.string.developer_model_release_picker_title)) },
                    text = {
                        Text(
                            stringResource(R.string.developer_model_release_installed_success),
                            Modifier.padding(top = AppSpacing.section),
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = viewModel.models::dismissModelReleasePicker) {
                            ButtonLabel(stringResource(R.string.ok_button))
                        }
                    },
                )
            }
        }
    }
}

package ru.landilf.memeorganizer.presentation.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.presentation.common.AppLinearProgressIndicator as LinearProgressIndicator
import ru.landilf.memeorganizer.presentation.common.ErrorDetails
import ru.landilf.memeorganizer.presentation.common.OperationDialog
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

@Composable
internal fun DeveloperOperationDialog(viewModel: DeveloperViewModel, status: DebugExportStatus) {
    val exportedFile by viewModel.exportedFile.collectAsStateWithLifecycle()
    val testErrorDetails by viewModel.testErrorDetails.collectAsStateWithLifecycle()
    val cancelling by viewModel.cancelling.collectAsStateWithLifecycle()
    val reindexedCount by viewModel.reindexedCount.collectAsStateWithLifecycle()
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
                            DebugExportStatus.SavingLogFolder ->
                                DeveloperProgress(R.string.developer_log_folder_saving)

                            DebugExportStatus.LogFolderError ->
                                Text(
                                    stringResource(
                                        R.string.settings_automatic_backup_directory_error
                                    )
                                )

                            DebugExportStatus.Exporting ->
                                DeveloperProgress(R.string.developer_export_in_progress)

                            DebugExportStatus.Reindexing ->
                                DeveloperProgress(R.string.developer_reindexing)

                            DebugExportStatus.TestingFusion ->
                                DeveloperProgress(R.string.developer_fusion_smoke_testing)

                            DebugExportStatus.TestingOcr ->
                                DeveloperProgress(R.string.developer_ocr_smoke_testing)

                            DebugExportStatus.TestingAsr ->
                                DeveloperProgress(R.string.developer_asr_smoke_testing)

                            DebugExportStatus.SimulatingIndexingFailure ->
                                DeveloperProgress(R.string.developer_simulate_failure_running)

                            DebugExportStatus.ExportSuccess ->
                                Text(
                                    stringResource(R.string.developer_export_success, exportedFile),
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
                                    stringResource(R.string.developer_reindex_model_unavailable),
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
                                    stringResource(R.string.developer_fusion_smoke_unavailable),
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
                                    stringResource(R.string.developer_ocr_smoke_unavailable),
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
                                    stringResource(R.string.developer_asr_smoke_unavailable),
                                    Modifier.padding(top = AppSpacing.section),
                                )

                            DebugExportStatus.AsrTestError ->
                                Text(
                                    stringResource(R.string.developer_asr_smoke_error),
                                    Modifier.padding(top = AppSpacing.section),
                                )

                            DebugExportStatus.SimulatedIndexingFailure ->
                                Text(
                                    stringResource(R.string.developer_simulate_failure_success),
                                    Modifier.padding(top = AppSpacing.section),
                                )

                            DebugExportStatus.SimulatedIndexingFailureError ->
                                Text(
                                    stringResource(R.string.developer_simulate_failure_error),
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
}

@Composable
private fun DeveloperProgress(@StringRes messageRes: Int) {
    Text(stringResource(messageRes), Modifier.padding(top = AppSpacing.section))
    LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = AppSpacing.element))
}

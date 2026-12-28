package ru.landilf.memeorganizer.presentation.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.data.ml.ModelRelease
import ru.landilf.memeorganizer.presentation.common.AppCircularProgressIndicator as CircularProgressIndicator
import ru.landilf.memeorganizer.presentation.common.ButtonLabel
import ru.landilf.memeorganizer.presentation.common.ConfirmationDialog
import ru.landilf.memeorganizer.presentation.common.ErrorDetails
import ru.landilf.memeorganizer.presentation.common.dialogListMaxHeight
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

@Composable
fun DeveloperModelReleaseDialog(
    state: DeveloperModelReleaseUiState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onSelect: (ModelRelease) -> Unit,
    onConfirm: () -> Unit,
    onDismissSelection: () -> Unit,
    onCancelInstall: () -> Unit,
) {
    if (!state.visible) return
    val progress = state.progress
    if (progress != null) {
        ModelDownloadProgressDialog(progress, onCancelInstall)
        return
    }
    val selectedRelease = state.selectedRelease
    if (selectedRelease != null) {
        ModelReleaseConfirmationDialog(
            release = selectedRelease,
            onConfirm = onConfirm,
            onDismiss = onDismissSelection,
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.developer_model_release_picker_title)) },
        text = {
            Column {
                when {
                    state.loading -> LoadingContent(state.checkingCompatibility)
                    state.notice == ModelUpdateNotice.HttpError && state.httpStatus != null ->
                        Text(stringResource(R.string.model_download_http_error, state.httpStatus))
                    state.notice == ModelUpdateNotice.HttpError ||
                        state.notice == ModelUpdateNotice.Error ->
                        Text(stringResource(R.string.developer_model_release_error))
                    state.notice.message != null -> Text(stringResource(state.notice.message))
                    state.releases.isEmpty() ->
                        Text(stringResource(R.string.developer_model_release_picker_empty))
                    else ->
                        Column(
                            modifier =
                                Modifier.heightIn(max = dialogListMaxHeight())
                                    .verticalScroll(rememberScrollState())
                        ) {
                            state.releases.forEach { release ->
                                TextButton(
                                    onClick = { onSelect(release) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(Modifier.fillMaxWidth()) {
                                        SettingsSubsectionTitle(release.tag)
                                        val prereleaseLabel =
                                            stringResource(
                                                R.string.developer_model_release_prerelease
                                            )
                                        val installedLabel =
                                            stringResource(
                                                R.string.developer_model_release_installed
                                            )
                                        val label = buildString {
                                            append(release.title)
                                            if (release.isPrerelease) {
                                                append(" · ")
                                                append(prereleaseLabel)
                                            }
                                            if (release.tag == state.installedTag) {
                                                append(" · ")
                                                append(installedLabel)
                                            }
                                        }
                                        SettingsCaption(label)
                                        SettingsCaption(
                                            stringResource(
                                                R.string.developer_model_release_size,
                                                release.archiveSizeBytes / MEBIBYTE.toFloat(),
                                            )
                                        )
                                    }
                                }
                            }
                        }
                }
                state.errorDetails?.let { ErrorDetails(it) }
            }
        },
        confirmButton = {
            if (!state.loading && state.notice != ModelUpdateNotice.None) {
                TextButton(onClick = if (state.retryRelease != null) onConfirm else onRetry) {
                    ButtonLabel(stringResource(R.string.developer_model_release_retry))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { ButtonLabel(stringResource(R.string.cancel_button)) }
        },
    )
}

@Composable
private fun LoadingContent(checkingCompatibility: Boolean) {
    Column {
        Text(
            stringResource(
                if (checkingCompatibility) R.string.developer_model_release_checking_compatibility
                else R.string.developer_model_release_picker_loading
            )
        )
        CircularProgressIndicator(Modifier.padding(top = AppSpacing.section))
    }
}

@Composable
private fun ModelReleaseConfirmationDialog(
    release: ModelRelease,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    ConfirmationDialog(
        title = { Text(stringResource(R.string.developer_model_release_confirm_title)) },
        message = {
            Text(
                stringResource(
                    R.string.developer_model_release_confirm_message,
                    release.tag,
                    release.archiveSizeBytes / MEBIBYTE.toFloat(),
                )
            )
        },
        confirmLabel = R.string.dialog_download,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

private const val MEBIBYTE = 1024 * 1024

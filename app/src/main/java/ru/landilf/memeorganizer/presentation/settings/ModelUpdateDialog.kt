package ru.landilf.memeorganizer.presentation.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.data.ml.ModelRelease
import ru.landilf.memeorganizer.presentation.common.ButtonLabel
import ru.landilf.memeorganizer.presentation.common.ConfirmationDialog
import ru.landilf.memeorganizer.presentation.common.ErrorDetails

@Composable
fun ModelUpdateDialog(
    state: ModelUpdateUiState,
    onAccept: (ModelRelease) -> Unit,
    onPostpone: (ModelRelease) -> Unit,
    onCancel: () -> Unit,
    onDismissResult: () -> Unit,
) {
    if (state.resultVisible) {
        val retryRelease = state.available?.takeIf { state.notice.canRetry }
        val message = state.notice.message ?: R.string.settings_model_update_error
        AlertDialog(
            onDismissRequest = onDismissResult,
            title = { Text(stringResource(R.string.settings_model_package)) },
            text = {
                Column {
                    if (state.notice == ModelUpdateNotice.HttpError && state.httpStatus != null) {
                        Text(stringResource(R.string.model_download_http_error, state.httpStatus))
                    } else Text(stringResource(message))
                    state.errorDetails?.let { ErrorDetails(it) }
                }
            },
            confirmButton = {
                if (retryRelease != null) {
                    TextButton(onClick = { onAccept(retryRelease) }) {
                        ButtonLabel(stringResource(R.string.developer_model_release_retry))
                    }
                } else {
                    TextButton(onClick = onDismissResult) {
                        ButtonLabel(stringResource(R.string.ok_button))
                    }
                }
            },
            dismissButton = {
                if (retryRelease != null) {
                    TextButton(onClick = onDismissResult) {
                        ButtonLabel(stringResource(R.string.cancel_button))
                    }
                }
            },
        )
        return
    }
    state.progress?.let { progress ->
        ModelDownloadProgressDialog(progress, onCancel)
        return
    }
    val release = state.available ?: return
    ConfirmationDialog(
        title = { Text(stringResource(R.string.model_update_available_title)) },
        message = {
            Text(
                stringResource(
                    R.string.model_update_available_message,
                    release.tag,
                    release.archiveSizeBytes / (1024f * 1024f),
                )
            )
        },
        confirmLabel = R.string.dialog_download,
        onConfirm = { onAccept(release) },
        onDismiss = { onPostpone(release) },
    )
}

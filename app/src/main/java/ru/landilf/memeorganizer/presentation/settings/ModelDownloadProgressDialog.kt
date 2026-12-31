package ru.landilf.memeorganizer.presentation.settings

import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.data.ml.ModelDownloadProgress
import ru.landilf.memeorganizer.data.ml.ModelDownloadRetry
import ru.landilf.memeorganizer.presentation.common.AppLinearProgressIndicator as LinearProgressIndicator
import ru.landilf.memeorganizer.presentation.common.ButtonLabel
import ru.landilf.memeorganizer.presentation.common.ConfirmationDialog
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

@Composable
internal fun ModelDownloadProgressDialog(progress: ModelDownloadProgress, onCancel: () -> Unit) {
    var cancelling by rememberSaveable { mutableStateOf(false) }
    var confirmCancel by rememberSaveable { mutableStateOf(false) }
    if (confirmCancel) {
        ConfirmationDialog(
            title = R.string.model_update_cancel_title,
            message = R.string.model_update_cancel_message,
            confirmLabel = R.string.dialog_cancel_model_update,
            dismissLabel = R.string.dialog_continue,
            onConfirm = {
                confirmCancel = false
                cancelling = true
                onCancel()
            },
            onDismiss = { confirmCancel = false },
        )
        return
    }

    val fraction =
        when (progress) {
            is ModelDownloadProgress.Downloading -> {
                if (progress.totalBytes > 0) {
                    (progress.downloadedBytes.toFloat() / progress.totalBytes).coerceIn(0f, 1f)
                } else {
                    0f
                }
            }

            ModelDownloadProgress.Installing -> 1f
        }
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.model_update_progress_title)) },
        text = {
            Column {
                val retry = (progress as? ModelDownloadProgress.Downloading)?.retry
                Text(
                    when {
                        cancelling -> stringResource(R.string.operation_cancelling)
                        retry != null -> retryMessage(retry)
                        progress is ModelDownloadProgress.Downloading ->
                            stringResource(R.string.model_update_downloading)
                        else -> stringResource(R.string.model_update_installing)
                    }
                )
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.section),
                )
                if (progress is ModelDownloadProgress.Downloading) {
                    Text(
                        stringResource(
                            R.string.model_update_progress_percent,
                            (fraction * 100).toInt(),
                        ),
                        modifier = Modifier.padding(top = AppSpacing.element),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { confirmCancel = true }, enabled = !cancelling) {
                ButtonLabel(stringResource(R.string.cancel_button))
            }
        },
    )
}

@Composable
private fun retryMessage(retry: ModelDownloadRetry): String {
    val seconds by
        produceState(retry.secondsRemaining(SystemClock.elapsedRealtime()), retry) {
            while (true) {
                val now = SystemClock.elapsedRealtime()
                value = retry.secondsRemaining(now)
                if (value == 0) break
                delay((retry.retryAtElapsedMs - now - (value - 1) * 1000L).milliseconds)
            }
        }
    return if (seconds > 0) {
        stringResource(
            R.string.model_update_retry_wait,
            retry.attempt,
            retry.totalAttempts,
            seconds,
        )
    } else {
        stringResource(R.string.model_update_downloading)
    }
}

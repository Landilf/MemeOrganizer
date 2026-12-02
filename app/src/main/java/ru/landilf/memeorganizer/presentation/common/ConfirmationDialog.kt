package ru.landilf.memeorganizer.presentation.common

import androidx.annotation.StringRes
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ru.landilf.memeorganizer.R

@Composable
fun ConfirmationDialog(
    @StringRes title: Int,
    @StringRes message: Int,
    @StringRes confirmLabel: Int,
    @StringRes dismissLabel: Int = R.string.cancel_button,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) = ConfirmationDialog(
    title = { Text(stringResource(title)) },
    message = { Text(stringResource(message)) },
    confirmLabel = confirmLabel,
    dismissLabel = dismissLabel,
    onConfirm = onConfirm,
    onDismiss = onDismiss
)

@Composable
fun ConfirmationDialog(
    title: @Composable () -> Unit,
    message: @Composable () -> Unit,
    @StringRes confirmLabel: Int,
    @StringRes dismissLabel: Int = R.string.cancel_button,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = title,
        text = message,
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(dismissLabel))
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(confirmLabel))
            }
        }
    )
}

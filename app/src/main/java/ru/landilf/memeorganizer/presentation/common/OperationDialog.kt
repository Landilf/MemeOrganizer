package ru.landilf.memeorganizer.presentation.common

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ru.landilf.memeorganizer.R

@Composable
fun OperationDialog(
    title: String,
    busy: Boolean,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
    cancelling: Boolean = false,
    content: @Composable () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = content,
        confirmButton = {
            TextButton(onClick = if (busy) onCancel else onDismiss, enabled = !cancelling) {
                Text(stringResource(if (busy) R.string.cancel_button else R.string.ok_button))
            }
        }
    )
}

package ru.landilf.memeorganizer.presentation.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.landilf.memeorganizer.R

@Composable
fun OperationDialog(
    title: String,
    busy: Boolean,
    onCancel: (() -> Unit)?,
    onDismiss: () -> Unit,
    cancelling: Boolean = false,
    content: @Composable () -> Unit,
) {
    var busyContentHeight by remember { mutableIntStateOf(0) }
    val minContentHeight = with(LocalDensity.current) { busyContentHeight.toDp() }
    AlertDialog(
        modifier = Modifier.fillMaxWidth(),
        onDismissRequest = { if (!busy || onCancel == null) onDismiss() },
        title = { Text(title) },
        text = {
            Box(
                Modifier.fillMaxWidth()
                    .heightIn(min = if (busy) 0.dp else minContentHeight)
                    .onSizeChanged { if (busy) busyContentHeight = it.height }
            ) {
                content()
            }
        },
        confirmButton = {
            val label =
                when {
                    !busy -> R.string.ok_button
                    onCancel == null -> R.string.operation_continue_in_background
                    else -> R.string.cancel_button
                }
            TextButton(
                onClick = if (busy && onCancel != null) onCancel else onDismiss,
                enabled = !cancelling,
            ) {
                ButtonLabel(stringResource(label))
            }
        },
    )
}

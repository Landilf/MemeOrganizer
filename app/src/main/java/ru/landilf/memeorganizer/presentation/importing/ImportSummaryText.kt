package ru.landilf.memeorganizer.presentation.importing

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ru.landilf.memeorganizer.R

@Composable
fun ImportSummary.asText(): String =
    when (this) {
        is ImportSummary.Completed ->
            stringResource(R.string.import_summary, imported, duplicates, failed)

        is ImportSummary.Interrupted -> stringResource(R.string.import_interrupted, imported)
    }

@Composable
fun ImportSummaryDialog(summary: ImportSummary, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (summary is ImportSummary.Interrupted) R.string.import_interrupted_title
                    else R.string.import_summary_title
                )
            )
        },
        text = { Text(summary.asText()) },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok_button)) }
        },
    )
}

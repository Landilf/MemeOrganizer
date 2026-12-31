package ru.landilf.memeorganizer.presentation.importing

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.presentation.common.ButtonLabel

@Composable
fun ImportSummary.asText(): String =
    when (this) {
        is ImportSummary.Completed ->
            buildString {
                append(stringResource(R.string.import_summary, imported, duplicates, failed))
                if (detailsConflict) append(stringResource(R.string.import_details_conflict))
                if (trashed > 0) append(stringResource(R.string.import_trashed, trashed))
                if (unsupported > 0)
                    append(stringResource(R.string.import_unsupported_delete, unsupported))
            }

        ImportSummary.DraftUnavailable -> stringResource(R.string.import_draft_unavailable)
        is ImportSummary.Interrupted ->
            stringResource(
                if (queueFailed) R.string.import_queue_failed else R.string.import_interrupted,
                imported,
            )
    }

@Composable
fun ImportSummaryDialog(summary: ImportSummary, onDismiss: () -> Unit) {
    if (summary is ImportSummary.Completed && summary.originals.isNotEmpty()) {
        OriginalRemovalDialog(summary.originals, summary.asText() + "\n\n") { onDismiss() }
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (summary is ImportSummary.Completed) R.string.import_summary_title
                    else R.string.import_interrupted_title
                )
            )
        },
        text = { Text(summary.asText()) },
        confirmButton = {
            TextButton(onClick = onDismiss) { ButtonLabel(stringResource(R.string.ok_button)) }
        },
    )
}

package ru.landilf.memeorganizer.presentation

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.presentation.common.ButtonLabel
import ru.landilf.memeorganizer.presentation.indexing.ManualIndexingRequest
import ru.landilf.memeorganizer.presentation.library.LibraryViewModel

@Composable
internal fun LibraryIndexingDialogs(
    libraryViewModel: LibraryViewModel,
    manualIndexingRequest: ManualIndexingRequest?,
    onDismissRequest: () -> Unit,
    onScheduled: () -> Unit,
) {
    val context = LocalContext.current
    val indexingFailure by libraryViewModel.indexingFailure.collectAsStateWithLifecycle()
    indexingFailure?.let { failure ->
        AlertDialog(
            onDismissRequest = libraryViewModel::dismissIndexingFailure,
            title = { Text(stringResource(R.string.indexing_failure_title)) },
            text = { Text(stringResource(R.string.indexing_failure_message, failure.reason)) },
            confirmButton = {
                TextButton(onClick = libraryViewModel::retryIndexingFailure) {
                    ButtonLabel(stringResource(R.string.indexing_failure_retry))
                }
            },
            dismissButton = {
                TextButton(onClick = libraryViewModel::dismissIndexingFailure) {
                    ButtonLabel(stringResource(R.string.cancel_button))
                }
            },
        )
    }
    manualIndexingRequest?.let { request ->
        val resources = LocalResources.current
        AlertDialog(
            onDismissRequest = { onDismissRequest() },
            title = {
                Text(
                    stringResource(
                        if (request.onlyIncomplete) {
                            R.string.library_process_incomplete_title
                        } else R.string.library_reprocess_all_title
                    )
                )
            },
            text = {
                Text(
                    stringResource(
                        if (request.onlyIncomplete) R.string.library_process_incomplete_message
                        else R.string.library_reprocess_all_message,
                        request.memeIds.size,
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDismissRequest()
                        libraryViewModel.scheduleManualIndexing(
                            memeIds = request.memeIds,
                            onScheduled = { count ->
                                onScheduled()
                                Toast.makeText(
                                        context,
                                        resources.getString(
                                            R.string.library_indexing_scheduled,
                                            count,
                                        ),
                                        Toast.LENGTH_SHORT,
                                    )
                                    .show()
                            },
                            onError = {
                                Toast.makeText(
                                        context,
                                        R.string.library_indexing_schedule_error,
                                        Toast.LENGTH_SHORT,
                                    )
                                    .show()
                            },
                        )
                    }
                ) {
                    ButtonLabel(stringResource(R.string.library_reprocess_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { onDismissRequest() }) {
                    ButtonLabel(stringResource(R.string.cancel_button))
                }
            },
        )
    }
}

package ru.landilf.memeorganizer.presentation

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.presentation.common.ButtonLabel
import ru.landilf.memeorganizer.presentation.library.AlbumPickerDialog
import ru.landilf.memeorganizer.presentation.library.DeleteMemesConfirmationDialog
import ru.landilf.memeorganizer.presentation.library.LibraryViewModel

internal enum class SelectionDialog {
    AddToAlbum,
    Delete,
}

@Composable
internal fun LibraryDeleteError(libraryViewModel: LibraryViewModel) {
    val deleteError by libraryViewModel.deleteError.collectAsStateWithLifecycle()
    if (deleteError)
        AlertDialog(
            onDismissRequest = libraryViewModel::clearDeleteError,
            title = { Text(stringResource(R.string.library_delete_error)) },
            confirmButton = {
                TextButton(onClick = libraryViewModel::clearDeleteError) {
                    ButtonLabel(stringResource(R.string.ok_button))
                }
            },
        )
}

@Composable
internal fun LibrarySelectionDialogs(
    dialog: SelectionDialog?,
    libraryViewModel: LibraryViewModel,
    selection: MemeSelection,
    onDismiss: () -> Unit,
) {
    fun finish() {
        selection.clear()
        onDismiss()
    }

    when (dialog) {
        SelectionDialog.AddToAlbum ->
            AlbumPickerDialog(
                viewModel = libraryViewModel,
                memeIds = selection.ids,
                onAdded = ::finish,
                onDismiss = onDismiss,
            )
        SelectionDialog.Delete ->
            DeleteMemesConfirmationDialog(
                onConfirm = {
                    libraryViewModel.delete(selection.ids, it)
                    finish()
                },
                onDismiss = onDismiss,
            )
        null -> Unit
    }
}

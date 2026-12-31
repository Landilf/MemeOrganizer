package ru.landilf.memeorganizer.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.album.Album
import ru.landilf.memeorganizer.presentation.common.ConfirmationDialog
import ru.landilf.memeorganizer.presentation.library.AlbumDialog
import ru.landilf.memeorganizer.presentation.library.AlbumNameError
import ru.landilf.memeorganizer.presentation.library.CreateAlbumDialog
import ru.landilf.memeorganizer.presentation.library.LibraryViewModel

@Composable
internal fun LibraryAlbumDialogs(
    libraryViewModel: LibraryViewModel,
    albums: List<Album>,
    action: AlbumAction?,
    onActionChange: (AlbumAction?) -> Unit,
    onDeleted: (Set<Long>) -> Unit,
) {
    val dismiss: () -> Unit = { onActionChange(null) }
    val albumDeleteIds = (action as? AlbumAction.Delete)?.ids.orEmpty()
    val albumEditError by libraryViewModel.albumEditError.collectAsStateWithLifecycle()
    if (action is AlbumAction.Create) {
        CreateAlbumDialog(viewModel = libraryViewModel, onCreated = dismiss, onDismiss = dismiss)
    }
    if (action is AlbumAction.Edit) {
        val albumToEdit = albums.firstOrNull { it.id == action.id } ?: return
        val errorText =
            when (albumEditError) {
                AlbumNameError.EmptyName -> R.string.albums_edit_error_empty
                AlbumNameError.Duplicate -> R.string.albums_edit_error_duplicate
                AlbumNameError.Failed -> R.string.albums_edit_error_failed
                null -> null
            }
        AlbumDialog(
            title = R.string.albums_edit_title,
            confirmLabel = R.string.edit_save,
            initialHideFromHome = albumToEdit.hideFromHome,
            name = action.name,
            errorText = errorText,
            onNameChange = {
                onActionChange(action.copy(name = it))
                libraryViewModel.clearAlbumEditError()
            },
            onConfirm = { libraryViewModel.editAlbum(albumToEdit.id, action.name, it, dismiss) },
            onDismiss = {
                libraryViewModel.clearAlbumEditError()
                dismiss()
            },
        )
    }
    if (albumDeleteIds.isNotEmpty()) {
        val multiple = albumDeleteIds.size > 1
        ConfirmationDialog(
            title =
                if (multiple) R.string.albums_delete_many_title else R.string.albums_delete_title,
            message =
                if (multiple) R.string.albums_delete_many_message
                else R.string.albums_delete_message,
            confirmLabel = R.string.dialog_delete,
            onConfirm = {
                libraryViewModel.deleteAlbums(albumDeleteIds) {
                    onDeleted(albumDeleteIds)
                    dismiss()
                }
            },
            onDismiss = { dismiss() },
        )
    }
}

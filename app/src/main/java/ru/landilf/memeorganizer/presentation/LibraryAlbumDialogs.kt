package ru.landilf.memeorganizer.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.album.Album
import ru.landilf.memeorganizer.presentation.common.ConfirmationDialog
import ru.landilf.memeorganizer.presentation.library.AlbumNameDialog
import ru.landilf.memeorganizer.presentation.library.AlbumNameError
import ru.landilf.memeorganizer.presentation.library.CreateAlbumDialog
import ru.landilf.memeorganizer.presentation.library.LibraryViewModel

@Composable
internal fun LibraryAlbumDialogs(
    libraryViewModel: LibraryViewModel,
    albumDialogVisible: Boolean,
    albumToRename: Album?,
    albumDeleteIds: Set<Long>,
    onCloseCreate: () -> Unit,
    renamedAlbumName: String,
    onRenameInput: (String) -> Unit,
    onCloseRename: () -> Unit,
    onCloseDelete: () -> Unit,
    onDeleted: (Set<Long>) -> Unit,
) {
    val albumRenameError by libraryViewModel.albumRenameError.collectAsStateWithLifecycle()
    if (albumDialogVisible) {
        CreateAlbumDialog(
            viewModel = libraryViewModel,
            onCreated = onCloseCreate,
            onDismiss = onCloseCreate,
        )
    }
    if (albumToRename != null) {
        val errorText =
            when (albumRenameError) {
                AlbumNameError.EmptyName -> R.string.albums_rename_error_empty
                AlbumNameError.Duplicate -> R.string.albums_rename_error_duplicate
                AlbumNameError.Failed -> R.string.albums_rename_error_failed
                null -> null
            }
        AlbumNameDialog(
            title = R.string.albums_rename_title,
            confirmLabel = R.string.albums_rename,
            name = renamedAlbumName,
            errorText = errorText,
            onNameChange = {
                onRenameInput(it)
                libraryViewModel.clearAlbumRenameError()
            },
            onConfirm = {
                libraryViewModel.renameAlbum(albumToRename.id, renamedAlbumName) { onCloseRename() }
            },
            onDismiss = {
                libraryViewModel.clearAlbumRenameError()
                onCloseRename()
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
                    onCloseDelete()
                }
            },
            onDismiss = { onCloseDelete() },
        )
    }
}

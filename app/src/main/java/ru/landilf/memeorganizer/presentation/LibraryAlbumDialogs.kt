package ru.landilf.memeorganizer.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.album.Album
import ru.landilf.memeorganizer.presentation.common.ConfirmationDialog
import ru.landilf.memeorganizer.presentation.library.AlbumNameDialog
import ru.landilf.memeorganizer.presentation.library.AlbumNameError
import ru.landilf.memeorganizer.presentation.library.LibraryViewModel

@Composable
internal fun LibraryAlbumDialogs(
    libraryViewModel: LibraryViewModel,
    albumDialogVisible: Boolean,
    albumToRename: Album?,
    albumToDelete: Album?,
    onCloseCreate: () -> Unit,
    renamedAlbumName: String,
    onRenameInput: (String) -> Unit,
    onCloseRename: () -> Unit,
    onCloseDelete: () -> Unit,
    onDeleted: (Long) -> Unit,
) {
    val albumCreationError by libraryViewModel.albumCreationError.collectAsStateWithLifecycle()
    val albumRenameError by libraryViewModel.albumRenameError.collectAsStateWithLifecycle()
    if (albumDialogVisible) {
        var albumName by rememberSaveable { mutableStateOf("") }
        val errorText =
            when (albumCreationError) {
                AlbumNameError.EmptyName -> R.string.albums_create_error_empty
                AlbumNameError.Duplicate -> R.string.albums_create_error_duplicate
                AlbumNameError.Failed -> R.string.albums_create_error_failed
                null -> null
            }
        AlbumNameDialog(
            title = R.string.albums_create_title,
            confirmLabel = R.string.albums_create,
            name = albumName,
            errorText = errorText,
            onNameChange = {
                albumName = it
                libraryViewModel.clearAlbumCreationError()
            },
            onConfirm = { libraryViewModel.createAlbum(albumName) { onCloseCreate() } },
            onDismiss = {
                libraryViewModel.clearAlbumCreationError()
                onCloseCreate()
            },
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
    if (albumToDelete != null) {
        ConfirmationDialog(
            title = R.string.albums_delete_title,
            message = R.string.albums_delete_message,
            confirmLabel = R.string.dialog_delete,
            onConfirm = {
                libraryViewModel.deleteAlbum(albumToDelete.id) {
                    onDeleted(albumToDelete.id)
                    onCloseDelete()
                }
            },
            onDismiss = { onCloseDelete() },
        )
    }
}

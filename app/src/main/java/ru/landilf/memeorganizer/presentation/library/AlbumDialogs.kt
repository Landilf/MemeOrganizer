package ru.landilf.memeorganizer.presentation.library

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.album.Album
import ru.landilf.memeorganizer.presentation.common.AnimatedSection
import ru.landilf.memeorganizer.presentation.common.AppCircularProgressIndicator
import ru.landilf.memeorganizer.presentation.common.ButtonLabel
import ru.landilf.memeorganizer.presentation.common.ConfirmationDialog
import ru.landilf.memeorganizer.presentation.common.dialogListMaxHeight
import ru.landilf.memeorganizer.presentation.settings.SettingsSwitchRow
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

@Composable
fun AlbumDialog(
    @StringRes title: Int,
    @StringRes confirmLabel: Int,
    name: String,
    @StringRes errorText: Int?,
    saving: Boolean = false,
    onNameChange: (String) -> Unit,
    initialHideFromHome: Boolean = false,
    onConfirm: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var hideFromHome by rememberSaveable { mutableStateOf(initialHideFromHome) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    fun hideKeyboard() {
        keyboard?.hide()
        focusManager.clearFocus()
    }
    AlertDialog(
        onDismissRequest = {
            if (saving) return@AlertDialog
            hideKeyboard()
            onDismiss()
        },
        title = { Text(stringResource(title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !saving,
                    value = name,
                    onValueChange = onNameChange,
                    label = { Text(stringResource(R.string.albums_name)) },
                    singleLine = true,
                    isError = errorText != null,
                )
                AnimatedSection {
                    if (errorText != null) {
                        Text(
                            text = stringResource(errorText),
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = AppSpacing.element),
                        )
                    }
                }
                SettingsSwitchRow(
                    label = stringResource(R.string.albums_hide_from_home),
                    checked = hideFromHome,
                    onCheckedChange = { if (!saving) hideFromHome = it },
                    modifier = Modifier.padding(top = AppSpacing.element),
                )
                Text(
                    stringResource(R.string.albums_hide_from_home_hint),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving,
                onClick = {
                    if (name.isNotBlank()) hideKeyboard()
                    onConfirm(hideFromHome)
                },
            ) {
                ButtonLabel(stringResource(confirmLabel))
            }
        },
        dismissButton = {
            TextButton(
                enabled = !saving,
                onClick = {
                    hideKeyboard()
                    onDismiss()
                },
            ) {
                ButtonLabel(stringResource(R.string.cancel_button))
            }
        },
    )
}

@Composable
internal fun CreateAlbumDialog(
    viewModel: LibraryViewModel,
    memeIds: Set<Long> = emptySet(),
    onCreated: () -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    val saving by viewModel.creatingAlbum.collectAsStateWithLifecycle()
    val error by viewModel.albumCreationError.collectAsStateWithLifecycle()
    AlbumDialog(
        title = R.string.albums_create_title,
        confirmLabel =
            if (memeIds.isEmpty()) R.string.albums_create else R.string.albums_create_and_add,
        name = name,
        saving = saving,
        errorText =
            when (error) {
                AlbumNameError.EmptyName -> R.string.albums_create_error_empty
                AlbumNameError.Duplicate -> R.string.albums_create_error_duplicate
                AlbumNameError.Failed -> R.string.albums_create_error_failed
                null -> null
            },
        onNameChange = {
            name = it
            viewModel.clearAlbumCreationError()
        },
        onConfirm = { viewModel.createAlbum(name, memeIds, it, onCreated) },
        onDismiss = {
            viewModel.clearAlbumCreationError()
            onDismiss()
        },
    )
}

@Composable
internal fun AlbumPickerDialog(
    viewModel: LibraryViewModel,
    memeIds: Set<Long>,
    excludedAlbumId: Long? = null,
    onAdded: () -> Unit,
    onDismiss: () -> Unit,
) {
    val albums by viewModel.albums.collectAsStateWithLifecycle()
    val targets = albums?.filterNot { it.id == excludedAlbumId }
    var creating by rememberSaveable { mutableStateOf(false) }
    if (creating || targets?.isEmpty() == true) {
        CreateAlbumDialog(
            viewModel = viewModel,
            memeIds = memeIds,
            onCreated = onAdded,
            onDismiss = { if (targets.isNullOrEmpty()) onDismiss() else creating = false },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.albums_add_memes_title)) },
        text = {
            if (targets == null) {
                AppCircularProgressIndicator()
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = dialogListMaxHeight())) {
                    items(items = targets, key = Album::id) { album ->
                        TextButton(
                            onClick = { viewModel.addMemesToAlbum(album.id, memeIds, onAdded) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(album.name)
                                if (album.hideFromHome) {
                                    Text(
                                        stringResource(R.string.albums_hidden_from_home),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { creating = true }) {
                ButtonLabel(stringResource(R.string.albums_create))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { ButtonLabel(stringResource(R.string.cancel_button)) }
        },
    )
}

@Composable
internal fun RemoveFromAlbumConfirmationDialog(
    count: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    ConfirmationDialog(
        title = R.string.albums_remove_memes,
        message =
            if (count == 1) R.string.albums_remove_one_confirmation
            else R.string.albums_remove_confirmation,
        confirmLabel = R.string.dialog_remove,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

@Composable
fun DeleteMemesConfirmationDialog(onConfirm: (Boolean) -> Unit, onDismiss: () -> Unit) {
    val trash = LocalUseTrash.current
    ConfirmationDialog(
        title = R.string.library_delete_title,
        message = if (trash) R.string.trash_move_message else R.string.library_delete_message,
        confirmLabel = if (trash) R.string.trash_move else R.string.dialog_delete,
        onConfirm = { onConfirm(trash) },
        onDismiss = onDismiss,
    )
}

internal val LocalUseTrash = androidx.compose.runtime.staticCompositionLocalOf { true }

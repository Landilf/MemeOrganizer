package ru.landilf.memeorganizer.presentation.album

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import java.io.File
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.album.Album
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingStatus
import ru.landilf.memeorganizer.presentation.common.ActionMenuItem
import ru.landilf.memeorganizer.presentation.common.AnimatedDropdownMenu
import ru.landilf.memeorganizer.presentation.common.AppCircularProgressIndicator as CircularProgressIndicator
import ru.landilf.memeorganizer.presentation.common.BackButton
import ru.landilf.memeorganizer.presentation.common.CancelSelectionButton
import ru.landilf.memeorganizer.presentation.common.EmptyState
import ru.landilf.memeorganizer.presentation.common.MediaGrid
import ru.landilf.memeorganizer.presentation.common.MediaIndexingBadge
import ru.landilf.memeorganizer.presentation.common.MediaThumbnail
import ru.landilf.memeorganizer.presentation.common.SelectionAction
import ru.landilf.memeorganizer.presentation.rememberMemeSelection
import ru.landilf.memeorganizer.presentation.theme.AppSpacing
import ru.landilf.memeorganizer.presentation.theme.appTopBarColors

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AlbumContentsScreen(
    title: String,
    memes: List<Meme>,
    gridState: LazyGridState = rememberLazyGridState(),
    selectionResetVersion: Int = 0,
    loading: Boolean = false,
    indexingStatuses: Map<Long, MediaIndexingStatus>,
    onBack: () -> Unit,
    onMemeClick: (Meme) -> Unit,
    onIndexingFailure: (Long) -> Unit = {},
    onRemoveMemes: ((Set<Long>) -> Unit)? = null,
    onProcessAll: (() -> Unit)? = null,
    onProcessSelected: ((Set<Long>) -> Unit)? = null,
    album: Album?,
    onRenameAlbum: (Album) -> Unit,
    onDeleteAlbum: (Album) -> Unit,
    processingEnabled: Boolean = true,
) {
    val context = LocalContext.current
    val supportsSelection = onRemoveMemes != null || onProcessSelected != null
    var selected by rememberMemeSelection(selectionResetVersion)
    BackHandler(enabled = supportsSelection && selected.isNotEmpty()) { selected = emptySet() }
    BackHandler(enabled = !supportsSelection || selected.isEmpty(), onBack = onBack)
    Scaffold(
        topBar = {
            if (selected.isNotEmpty()) {
                CenterAlignedTopAppBar(
                    colors = appTopBarColors(),
                    title = { Text(stringResource(R.string.import_selected_count, selected.size)) },
                    navigationIcon = { CancelSelectionButton { selected = emptySet() } },
                    actions = {
                        if (onProcessSelected != null) {
                            IconButton(
                                onClick = { onProcessSelected(selected) },
                                enabled = processingEnabled,
                            ) {
                                Icon(
                                    Icons.Default.Refresh,
                                    stringResource(R.string.library_reprocess),
                                )
                            }
                        }
                    },
                )
            } else
                TopAppBar(
                    colors = appTopBarColors(),
                    title = { Text(title) },
                    navigationIcon = { BackButton(onBack) },
                    actions = {
                        if (album != null) {
                            AlbumActionsMenu(
                                onRename = { onRenameAlbum(album) },
                                onDelete = { onDeleteAlbum(album) },
                            )
                        }
                        if (onProcessAll != null) {
                            IconButton(
                                onClick = onProcessAll,
                                enabled = processingEnabled && !loading && memes.isNotEmpty(),
                            ) {
                                Icon(
                                    Icons.Default.Refresh,
                                    stringResource(R.string.library_reprocess),
                                )
                            }
                        }
                    },
                )
        },
        bottomBar = {
            if (onRemoveMemes != null && selected.isNotEmpty()) {
                NavigationBar {
                    SelectionAction(
                        stringResource(R.string.albums_remove_memes),
                        Icons.Default.Delete,
                        onClick = {
                            onRemoveMemes(selected)
                            selected = emptySet()
                        },
                    )
                }
            }
        },
    ) { padding ->
        if (loading) {
            Box(
                modifier = Modifier.padding(padding).fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else if (memes.isEmpty()) {
            EmptyState(
                message = stringResource(R.string.albums_contents_empty),
                supportingText =
                    if (album != null) {
                        stringResource(
                            R.string.albums_add_hint,
                            stringResource(R.string.navigation_home),
                            stringResource(R.string.albums_add_memes),
                        )
                    } else null,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(padding),
            )
        } else {
            MediaGrid(
                modifier = Modifier.fillMaxSize().padding(padding),
                state = gridState,
            ) {
                items(memes, key = Meme::id) { meme ->
                    Box(
                        Modifier.fillMaxWidth()
                            .aspectRatio(1f)
                            .combinedClickable(
                                onClick = {
                                    if (!supportsSelection || selected.isEmpty()) onMemeClick(meme)
                                    else {
                                        selected =
                                            if (meme.id in selected) {
                                                selected - meme.id
                                            } else {
                                                selected + meme.id
                                            }
                                    }
                                },
                                onLongClick =
                                    if (supportsSelection) {
                                        { selected = selected + meme.id }
                                    } else {
                                        null
                                    },
                            )
                    ) {
                        MediaThumbnail(
                            Uri.fromFile(File(context.filesDir, "memes/${meme.storedFileName}")),
                            meme.mimeType,
                            Modifier.fillMaxSize(),
                        )
                        MediaIndexingBadge(
                            status = indexingStatuses[meme.id],
                            modifier =
                                Modifier.align(Alignment.BottomEnd)
                                    .padding(AppSpacing.mediaGrid),
                            onClick =
                                if (indexingStatuses[meme.id] == MediaIndexingStatus.Failed) {
                                    { onIndexingFailure(meme.id) }
                                } else {
                                    null
                                },
                        )
                        if (meme.id in selected) {
                            Checkbox(
                                checked = true,
                                onCheckedChange = { selected = selected - meme.id },
                                modifier = Modifier.align(Alignment.TopEnd),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AlbumActionsMenu(onRename: () -> Unit, onDelete: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Default.MoreVert, stringResource(R.string.albums_manage))
        }
        AnimatedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            ActionMenuItem(
                0,
                2,
                stringResource(R.string.albums_rename),
                Icons.Default.Edit,
                fromBelow = false,
            ) {
                expanded = false
                onRename()
            }
            ActionMenuItem(
                1,
                2,
                stringResource(R.string.albums_delete),
                Icons.Default.Delete,
                fromBelow = false,
            ) {
                expanded = false
                onDelete()
            }
        }
    }
}

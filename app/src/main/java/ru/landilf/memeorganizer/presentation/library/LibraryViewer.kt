package ru.landilf.memeorganizer.presentation.library

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.model.meme.MemeMediaType
import ru.landilf.memeorganizer.presentation.MemeSelection
import ru.landilf.memeorganizer.presentation.common.ActionMenuItem
import ru.landilf.memeorganizer.presentation.common.AnimatedDropdownMenu
import ru.landilf.memeorganizer.presentation.common.AppCircularProgressIndicator as CircularProgressIndicator
import ru.landilf.memeorganizer.presentation.common.MediaPager
import ru.landilf.memeorganizer.presentation.common.PreviewCheckbox
import ru.landilf.memeorganizer.presentation.common.ViewerBottomBar
import ru.landilf.memeorganizer.presentation.common.ViewerTopBar
import ru.landilf.memeorganizer.presentation.theme.MediaViewerTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryViewer(
    memes: List<Meme>,
    initialId: Long,
    viewModel: LibraryViewModel,
    onBack: () -> Unit,
    currentAlbumId: Long? = null,
    selection: MemeSelection? = null,
    onCopy: (Meme) -> Unit = {},
    onShare: (Meme) -> Unit = {},
    onFavorite: (Meme, Boolean) -> Unit = { _, _ -> },
    onDeleted: (Long) -> Unit = {},
) {
    val edit by viewModel.edit.collectAsStateWithLifecycle()
    val suggestions by viewModel.tags.collectAsStateWithLifecycle()
    var visible by rememberSaveable { mutableStateOf(true) }
    var viewerInteraction by remember { mutableLongStateOf(0L) }
    var dialog by rememberSaveable(currentAlbumId) { mutableStateOf<ViewerDialog?>(null) }
    var secondaryMenuExpanded by rememberSaveable { mutableStateOf(false) }
    var hasShownMedia by remember(initialId) { mutableStateOf(false) }
    val context = LocalContext.current

    val systemShareMenu = LocalSystemShareMenu.current
    var sharingId by rememberSaveable { mutableStateOf<Long?>(null) }

    fun share(meme: Meme, asFile: Boolean = false, target: ShareTarget? = null) {
        shareMeme(context, meme, asFile, target)
            .onSuccess {
                sharingId = null
                if (target != null) viewModel.recordShareTarget(target.component.packageName)
                viewModel.markMemeUsed(meme.id)
                onShare(meme)
            }
            .onFailure { error ->
                AppLogger.app { "media.share.failed type=${error.javaClass.simpleName}" }
                val message =
                    if (target == null) R.string.library_share_error
                    else R.string.library_share_target_error
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
    }

    sharingId?.let { id ->
        val selected = memes.firstOrNull { it.id == id }
        if (selected != null) {
            ShareMenu(
                meme = selected,
                loadPreferences = viewModel::sharePreferences,
                saveTypes = viewModel::saveShareTypes,
                saveAction = viewModel::setShareActionVisible,
                onDismiss = { sharingId = null },
                onShare = { target -> share(selected, target = target) },
            )
        } else if (hasShownMedia) {
            LaunchedEffect(id) { sharingId = null }
        }
    }

    val export = rememberMemeExport(memes, viewModel)
    BackHandler(enabled = edit == null) { onBack() }
    LaunchedEffect(memes) {
        if (
            selection != null && selection.ids.isNotEmpty() && (memes.isNotEmpty() || hasShownMedia)
        ) {
            selection.retainVisible(memes.mapTo(hashSetOf(), Meme::id))
        }
        if (memes.isNotEmpty()) {
            hasShownMedia = true
        } else if (hasShownMedia) {
            onBack()
        }
    }
    if (memes.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }
    val pager =
        rememberPagerState(
            initialPage = memes.indexOfFirst { it.id == initialId }.coerceAtLeast(0),
            pageCount = { memes.size },
        )
    LaunchedEffect(memes.size) {
        if (pager.currentPage >= memes.size) {
            pager.scrollToPage(memes.lastIndex)
        }
    }
    dialog?.let { request ->
        ViewerActionDialog(request, memes, viewModel, currentAlbumId, onDeleted) { dialog = null }
    }
    edit?.let {
        MemeEditDialog(
            it,
            suggestions,
            viewModel::updateDescription,
            viewModel::updateTags,
            viewModel::saveEditor,
            viewModel::closeEditor,
        )
    }
    val density = LocalDensity.current
    var bottomBarHeight by remember(density) { mutableStateOf(0.dp) }
    MediaViewerTheme(visible, onInteraction = { viewerInteraction++ }) {
        MediaPager(
            pager,
            memes,
            key = Meme::id,
            uri = { Uri.fromFile(File(context.filesDir, "memes/${it.storedFileName}")) },
            mimeType = Meme::mimeType,
            controlsVisible = visible,
            onDismiss = onBack,
            interactionVersion = viewerInteraction,
            bottomBarHeight = bottomBarHeight,
            autoHideEnabled =
                sharingId == null && !secondaryMenuExpanded && edit == null && dialog == null,
        ) {
            visible = !visible
        }
        ViewerTopBar(visible, onBack) {
            Text(
                stringResource(R.string.media_viewer_position, pager.currentPage + 1, memes.size),
                Modifier.padding(end = 20.dp),
            )
            if (selection != null) {
                memes.getOrNull(pager.currentPage)?.let { meme ->
                    PreviewCheckbox(meme.fileName, meme.id in selection.ids) {
                        selection.toggle(meme.id)
                    }
                }
            }
        }
        ViewerBottomBar(visible, onHeight = { bottomBarHeight = it }) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                IconButton(
                    onClick = {
                        memes.getOrNull(pager.currentPage)?.let { meme ->
                            val isFavorite = !meme.isFavorite
                            viewModel.setFavorite(meme, isFavorite) { onFavorite(meme, isFavorite) }
                        }
                    }
                ) {
                    Icon(
                        if (memes.getOrNull(pager.currentPage)?.isFavorite == true) {
                            Icons.Default.Favorite
                        } else {
                            Icons.Default.FavoriteBorder
                        },
                        stringResource(
                            if (memes.getOrNull(pager.currentPage)?.isFavorite == true) {
                                R.string.library_remove_favorite
                            } else {
                                R.string.library_favorite
                            }
                        ),
                    )
                }
                IconButton(
                    onClick = {
                        memes.getOrNull(pager.currentPage)?.let { viewModel.openEditor(it.id) }
                    }
                ) {
                    Icon(Icons.Default.Edit, stringResource(R.string.edit_title))
                }
                IconButton(
                    onClick = {
                        memes.getOrNull(pager.currentPage)?.let {
                            if (systemShareMenu) share(it) else sharingId = it.id
                        }
                    }
                ) {
                    Icon(Icons.Default.Share, stringResource(R.string.library_share))
                }
                if (memes.getOrNull(pager.currentPage)?.mediaType != MemeMediaType.Video) {
                    IconButton(
                        onClick = {
                            memes.getOrNull(pager.currentPage)?.let { meme ->
                                copyMemeToClipboard(context, meme)
                                    .onSuccess {
                                        viewModel.markMemeUsed(meme.id)
                                        Toast.makeText(
                                                context,
                                                R.string.library_copy_success,
                                                Toast.LENGTH_SHORT,
                                            )
                                            .show()
                                        onCopy(meme)
                                    }
                                    .onFailure { error ->
                                        AppLogger.app {
                                            "media.copy.failed type=${error.javaClass.simpleName}"
                                        }
                                        Toast.makeText(
                                                context,
                                                R.string.library_copy_error,
                                                Toast.LENGTH_SHORT,
                                            )
                                            .show()
                                    }
                            }
                        }
                    ) {
                        Icon(Icons.Default.ContentCopy, stringResource(R.string.library_copy))
                    }
                }
                Box {
                    IconButton(onClick = { secondaryMenuExpanded = true }) {
                        Icon(Icons.Default.MoreVert, stringResource(R.string.library_more_actions))
                    }
                    AnimatedDropdownMenu(
                        expanded = secondaryMenuExpanded,
                        onDismissRequest = { secondaryMenuExpanded = false },
                        offset = DpOffset(x = 16.dp, y = 0.dp),
                    ) {
                        val gif =
                            memes.getOrNull(pager.currentPage)?.takeIf {
                                systemShareMenu && it.mediaType == MemeMediaType.Gif
                            }
                        val infoIndex = if (currentAlbumId != null) 4 else 3
                        val itemCount = infoIndex + if (gif != null) 2 else 1
                        ActionMenuItem(
                            0,
                            itemCount,
                            stringResource(R.string.library_export),
                            Icons.Default.FileDownload,
                            onClick = {
                                val meme =
                                    memes.getOrNull(pager.currentPage) ?: return@ActionMenuItem
                                secondaryMenuExpanded = false
                                export(meme)
                            },
                        )
                        ActionMenuItem(
                            1,
                            itemCount,
                            stringResource(R.string.library_delete),
                            Icons.Default.Delete,
                            onClick = {
                                secondaryMenuExpanded = false
                                dialog =
                                    memes.getOrNull(pager.currentPage)?.let {
                                        ViewerDialog(ViewerAction.Delete, it.id)
                                    }
                            },
                        )
                        ActionMenuItem(
                            2,
                            itemCount,
                            stringResource(R.string.albums_add_memes),
                            Icons.Default.Collections,
                            onClick = {
                                secondaryMenuExpanded = false
                                dialog =
                                    memes.getOrNull(pager.currentPage)?.let {
                                        ViewerDialog(ViewerAction.Add, it.id)
                                    }
                            },
                        )
                        if (currentAlbumId != null) {
                            ActionMenuItem(
                                3,
                                itemCount,
                                stringResource(R.string.albums_remove_meme),
                                Icons.Default.Remove,
                                onClick = {
                                    secondaryMenuExpanded = false
                                    dialog =
                                        memes.getOrNull(pager.currentPage)?.let {
                                            ViewerDialog(ViewerAction.Remove, it.id)
                                        }
                                },
                            )
                        }
                        ActionMenuItem(
                            infoIndex,
                            itemCount,
                            stringResource(R.string.library_file_info),
                            Icons.Default.Info,
                            onClick = {
                                secondaryMenuExpanded = false
                                dialog =
                                    memes.getOrNull(pager.currentPage)?.let {
                                        ViewerDialog(ViewerAction.Info, it.id)
                                    }
                            },
                        )
                        if (gif != null) {
                            ActionMenuItem(
                                infoIndex + 1,
                                itemCount,
                                stringResource(R.string.library_share_as_file),
                                Icons.Default.Share,
                                onClick = {
                                    secondaryMenuExpanded = false
                                    share(gif, asFile = true)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberMemeExport(memes: List<Meme>, viewModel: LibraryViewModel): (Meme) -> Unit {
    val context = LocalContext.current
    var pendingExportId by rememberSaveable { mutableStateOf<Long?>(null) }
    val exportLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) {
            destination ->
            val meme = pendingExportId?.let { id -> memes.firstOrNull { it.id == id } }
            pendingExportId = null
            if (destination != null && meme != null) {
                viewModel.exportMeme(
                    meme = meme,
                    destination = destination,
                    onSuccess = {
                        Toast.makeText(context, R.string.library_export_success, Toast.LENGTH_SHORT)
                            .show()
                    },
                    onFailure = {
                        Toast.makeText(context, R.string.library_export_error, Toast.LENGTH_SHORT)
                            .show()
                    },
                )
            }
        }
    return { meme ->
        pendingExportId = meme.id
        exportLauncher.launch(meme.fileName)
    }
}

private enum class ViewerAction {
    Delete,
    Remove,
    Add,
    Info,
}

private data class ViewerDialog(val action: ViewerAction, val memeId: Long) : java.io.Serializable

@Composable
private fun ViewerActionDialog(
    request: ViewerDialog,
    memes: List<Meme>,
    viewModel: LibraryViewModel,
    albumId: Long?,
    onDeleted: (Long) -> Unit,
    dismiss: () -> Unit,
) {
    val id = request.memeId
    when (request.action) {
        ViewerAction.Info ->
            memes.firstOrNull { it.id == id }?.let { FileInfoDialog(it, dismiss) }
                ?: LaunchedEffect(id) { dismiss() }
        ViewerAction.Delete ->
            DeleteMemesConfirmationDialog(
                onConfirm = { toTrash ->
                    viewModel.delete(setOf(id), toTrash) { onDeleted(id) }
                    dismiss()
                },
                onDismiss = dismiss,
            )
        ViewerAction.Remove ->
            if (albumId != null) {
                RemoveFromAlbumConfirmationDialog(
                    count = 1,
                    onConfirm = {
                        dismiss()
                        viewModel.removeMemesFromAlbum(albumId, setOf(id))
                    },
                    onDismiss = dismiss,
                )
            } else LaunchedEffect(id) { dismiss() }
        ViewerAction.Add ->
            AlbumPickerDialog(
                viewModel = viewModel,
                memeIds = setOf(id),
                excludedAlbumId = albumId,
                onAdded = { dismiss() },
                onDismiss = dismiss,
            )
    }
}

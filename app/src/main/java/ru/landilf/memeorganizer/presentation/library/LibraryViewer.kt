package ru.landilf.memeorganizer.presentation.library

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.core.storage.mediaContentUri
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.model.meme.MemeMediaType
import ru.landilf.memeorganizer.presentation.MemeSelection
import ru.landilf.memeorganizer.presentation.common.ActionMenuItem
import ru.landilf.memeorganizer.presentation.common.AnimatedDropdownMenu
import ru.landilf.memeorganizer.presentation.common.AppCircularProgressIndicator as CircularProgressIndicator
import ru.landilf.memeorganizer.presentation.common.BackButton
import ru.landilf.memeorganizer.presentation.common.MediaPager
import ru.landilf.memeorganizer.presentation.common.OperationDialog
import ru.landilf.memeorganizer.presentation.common.PreviewCheckbox
import ru.landilf.memeorganizer.presentation.common.observeViewerInteractions
import ru.landilf.memeorganizer.presentation.theme.AppSpacing
import ru.landilf.memeorganizer.presentation.theme.appTopBarColors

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
    var pendingDelete by rememberSaveable { mutableStateOf<Long?>(null) }
    var pendingRemoval by rememberSaveable(currentAlbumId) { mutableStateOf<Long?>(null) }
    var pendingAlbumMemeId by rememberSaveable { mutableStateOf<Long?>(null) }
    var secondaryMenuExpanded by rememberSaveable { mutableStateOf(false) }
    var infoId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pendingExportId by rememberSaveable { mutableStateOf<Long?>(null) }
    var hasShownMedia by remember(initialId) { mutableStateOf(false) }
    val context = LocalContext.current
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
    infoId?.let { id ->
        memes.firstOrNull { it.id == id }?.let { meme -> FileInfoDialog(meme) { infoId = null } }
            ?: LaunchedEffect(id) { infoId = null }
    }
    if (pendingDelete != null) {
        DeleteMemesConfirmationDialog(
            onConfirm = { toTrash ->
                pendingDelete?.let { id -> viewModel.delete(setOf(id), toTrash) { onDeleted(id) } }
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
    }
    if (currentAlbumId != null) {
        pendingRemoval?.let { id ->
            RemoveFromAlbumConfirmationDialog(
                count = 1,
                onConfirm = {
                    pendingRemoval = null
                    viewModel.removeMemesFromAlbum(currentAlbumId, setOf(id))
                },
                onDismiss = { pendingRemoval = null },
            )
        }
    }
    pendingAlbumMemeId?.let { memeId ->
        AlbumPickerDialog(
            viewModel = viewModel,
            memeIds = setOf(memeId),
            excludedAlbumId = currentAlbumId,
            onAdded = { pendingAlbumMemeId = null },
            onDismiss = { pendingAlbumMemeId = null },
        )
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
    Scaffold { padding ->
        Box(
            Modifier.fillMaxSize().padding(padding).observeViewerInteractions {
                viewerInteraction++
            }
        ) {
            MediaPager(
                pager,
                memes,
                key = Meme::id,
                uri = { Uri.fromFile(File(context.filesDir, "memes/${it.storedFileName}")) },
                mimeType = Meme::mimeType,
                controlsVisible = visible,
                interactionVersion = viewerInteraction,
                autoHideEnabled =
                    !secondaryMenuExpanded &&
                        infoId == null &&
                        edit == null &&
                        pendingAlbumMemeId == null &&
                        pendingDelete == null &&
                        pendingRemoval == null,
            ) {
                visible = !visible
            }
            if (visible) {
                TopAppBar(
                    colors = appTopBarColors(),
                    modifier = Modifier.align(Alignment.TopCenter),
                    windowInsets = WindowInsets(0, 0, 0, 0),
                    title = {},
                    navigationIcon = { BackButton(onBack) },
                    actions = {
                        Text(
                            stringResource(
                                R.string.media_viewer_position,
                                pager.currentPage + 1,
                                memes.size,
                            ),
                            Modifier.padding(end = 20.dp),
                        )
                        if (selection != null) {
                            memes.getOrNull(pager.currentPage)?.let { meme ->
                                PreviewCheckbox(meme.fileName, meme.id in selection.ids) {
                                    selection.toggle(meme.id)
                                }
                            }
                        }
                    },
                )
                BottomAppBar(
                    modifier = Modifier.align(Alignment.BottomCenter),
                    windowInsets = WindowInsets(0, 0, 0, 0),
                    contentColor = MaterialTheme.colorScheme.primary,
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        IconButton(
                            onClick = {
                                memes.getOrNull(pager.currentPage)?.let { meme ->
                                    val isFavorite = !meme.isFavorite
                                    viewModel.setFavorite(meme, isFavorite) {
                                        onFavorite(meme, isFavorite)
                                    }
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
                                memes.getOrNull(pager.currentPage)?.let {
                                    viewModel.openEditor(it.id)
                                }
                            }
                        ) {
                            Icon(Icons.Default.Edit, stringResource(R.string.edit_title))
                        }
                        IconButton(
                            onClick = {
                                memes.getOrNull(pager.currentPage)?.let { meme ->
                                    shareMeme(context, meme)
                                        .onSuccess {
                                            viewModel.markMemeUsed(meme.id)
                                            onShare(meme)
                                        }
                                        .onFailure { error ->
                                            AppLogger.app {
                                                "media.share.failed type=${error.javaClass.simpleName}"
                                            }
                                            Toast.makeText(
                                                    context,
                                                    R.string.library_share_error,
                                                    Toast.LENGTH_SHORT,
                                                )
                                                .show()
                                        }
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
                                Icon(
                                    Icons.Default.ContentCopy,
                                    stringResource(R.string.library_copy),
                                )
                            }
                        }
                        Box {
                            IconButton(onClick = { secondaryMenuExpanded = true }) {
                                Icon(
                                    Icons.Default.MoreVert,
                                    stringResource(R.string.library_more_actions),
                                )
                            }
                            AnimatedDropdownMenu(
                                expanded = secondaryMenuExpanded,
                                onDismissRequest = { secondaryMenuExpanded = false },
                                offset = DpOffset(x = 16.dp, y = 0.dp),
                            ) {
                                val itemCount = if (currentAlbumId != null) 5 else 4
                                ActionMenuItem(
                                    0,
                                    itemCount,
                                    stringResource(R.string.library_export),
                                    Icons.Default.FileDownload,
                                    onClick = {
                                        val meme =
                                            memes.getOrNull(pager.currentPage)
                                                ?: return@ActionMenuItem
                                        secondaryMenuExpanded = false
                                        pendingExportId = meme.id
                                        exportLauncher.launch(meme.fileName)
                                    },
                                )
                                ActionMenuItem(
                                    1,
                                    itemCount,
                                    stringResource(R.string.library_delete),
                                    Icons.Default.Delete,
                                    onClick = {
                                        secondaryMenuExpanded = false
                                        pendingDelete = memes.getOrNull(pager.currentPage)?.id
                                    },
                                )
                                ActionMenuItem(
                                    2,
                                    itemCount,
                                    stringResource(R.string.albums_add_memes),
                                    Icons.Default.Collections,
                                    onClick = {
                                        secondaryMenuExpanded = false
                                        pendingAlbumMemeId = memes.getOrNull(pager.currentPage)?.id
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
                                            pendingRemoval = memes.getOrNull(pager.currentPage)?.id
                                        },
                                    )
                                }
                                ActionMenuItem(
                                    itemCount - 1,
                                    itemCount,
                                    stringResource(R.string.library_file_info),
                                    Icons.Default.Info,
                                    onClick = {
                                        secondaryMenuExpanded = false
                                        infoId = memes.getOrNull(pager.currentPage)?.id
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun copyMemeToClipboard(context: android.content.Context, meme: Meme): Result<Unit> =
    runCatching {
        val uri = memeContentUri(context, meme)
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        val clip =
            ClipData(ClipDescription(meme.fileName, arrayOf(meme.mimeType)), ClipData.Item(uri))
        clipboard.setPrimaryClip(clip)
    }

private fun shareMeme(context: android.content.Context, meme: Meme): Result<Unit> = runCatching {
    val uri = memeContentUri(context, meme)
    val intent =
        Intent(Intent.ACTION_SEND)
            .setType(meme.mimeType)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .apply { clipData = ClipData.newRawUri(meme.fileName, uri) }
    context.startActivity(
        Intent.createChooser(intent, context.getString(R.string.library_share_chooser))
    )
}

private fun memeContentUri(context: android.content.Context, meme: Meme): Uri {
    val file = File(File(context.filesDir, "memes"), meme.storedFileName)
    check(file.isFile)
    return mediaContentUri(context, file, meme.fileName, meme.mimeType)
}

@Composable
private fun FileInfoDialog(meme: Meme, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val bytes by
        produceState<Long?>(null, meme.storedFileName) {
            value =
                withContext(Dispatchers.IO) {
                    val file = File(context.filesDir, "memes/${meme.storedFileName}")
                    if (file.isFile) file.length() else null
                }
        }
    val date =
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withZone(ZoneId.systemDefault())
    OperationDialog(
        title = stringResource(R.string.library_file_info),
        busy = false,
        onCancel = null,
        onDismiss = onDismiss,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.subsection),
        ) {
            FileInfoField(R.string.library_file_name, meme.fileName)
            FileInfoField(
                R.string.library_file_size,
                bytes?.let { Formatter.formatFileSize(context, it) }
                    ?: stringResource(R.string.library_info_missing),
            )
            FileInfoField(R.string.library_file_type, meme.mimeType)
            FileInfoField(R.string.library_file_added, date.format(meme.addedAt))
            FileInfoField(R.string.library_file_usage, meme.usageCount.toString())
            meme.lastUsedAt?.let { FileInfoField(R.string.library_file_last_used, date.format(it)) }
        }
    }
}

@Composable
private fun FileInfoField(@androidx.annotation.StringRes label: Int, value: String) {
    Column {
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

package ru.landilf.memeorganizer.presentation.library

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.core.storage.mediaContentUri
import ru.landilf.memeorganizer.domain.model.album.Album
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.model.meme.MemeMediaType
import ru.landilf.memeorganizer.presentation.common.AnimatedDropdownMenu
import ru.landilf.memeorganizer.presentation.common.AppCircularProgressIndicator as CircularProgressIndicator
import ru.landilf.memeorganizer.presentation.common.FloatingMenuItemSurface
import ru.landilf.memeorganizer.presentation.common.FullMedia
import ru.landilf.memeorganizer.presentation.common.LocalAlternativeDropdownMenus
import ru.landilf.memeorganizer.presentation.common.StaggeredMenuItem
import ru.landilf.memeorganizer.presentation.common.observeViewerInteractions

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryViewer(
    memes: List<Meme>,
    initialId: Long,
    viewModel: LibraryViewModel,
    onBack: () -> Unit,
    albums: List<Album> = emptyList(),
    currentAlbumId: Long? = null,
    onCopy: (Meme) -> Unit = {},
    onShare: (Meme) -> Unit = {},
    onFavorite: (Meme, Boolean) -> Unit = { _, _ -> },
) {
    val edit by viewModel.edit.collectAsStateWithLifecycle()
    val suggestions by viewModel.tags.collectAsStateWithLifecycle()
    var visible by rememberSaveable { mutableStateOf(true) }
    var viewerInteraction by remember { mutableLongStateOf(0L) }
    var pendingDelete by rememberSaveable { mutableStateOf<Long?>(null) }
    var albumPickerVisible by rememberSaveable { mutableStateOf(false) }
    var secondaryMenuExpanded by rememberSaveable { mutableStateOf(false) }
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
    LaunchedEffect(memes.isNotEmpty()) {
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
    if (pendingDelete != null) {
        DeleteMemesConfirmationDialog(
            onConfirm = {
                viewModel.delete(setOfNotNull(pendingDelete))
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
    }
    if (albumPickerVisible) {
        AlbumPickerDialog(
            albums = albums,
            excludedAlbumId = currentAlbumId,
            onAlbumSelected = { album ->
                memes.getOrNull(pager.currentPage)?.let { meme ->
                    viewModel.addMemesToAlbum(album.id, setOf(meme.id)) {
                        albumPickerVisible = false
                    }
                }
            },
            onDismiss = { albumPickerVisible = false },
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
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxSize(),
                key = { page -> memes.getOrNull(page)?.id ?: page },
            ) { page ->
                memes.getOrNull(page)?.let { meme ->
                    FullMedia(
                        Uri.fromFile(File(context.filesDir, "memes/${meme.storedFileName}")),
                        meme.mimeType,
                        Modifier.fillMaxSize(),
                        page == pager.settledPage,
                        visible,
                        interactionVersion = viewerInteraction,
                        autoHideEnabled =
                            !secondaryMenuExpanded &&
                                edit == null &&
                                !albumPickerVisible &&
                                pendingDelete == null,
                    ) {
                        visible = !visible
                    }
                }
            }
            if (visible) {
                TopAppBar(
                    modifier = Modifier.align(Alignment.TopCenter),
                    windowInsets = WindowInsets(0, 0, 0, 0),
                    colors =
                        TopAppBarDefaults.topAppBarColors(
                            navigationIconContentColor = MaterialTheme.colorScheme.primary,
                            actionIconContentColor = MaterialTheme.colorScheme.primary,
                        ),
                    title = {},
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                stringResource(R.string.back_button),
                            )
                        }
                    },
                    actions = {
                        Text(
                            stringResource(
                                R.string.media_viewer_position,
                                pager.currentPage + 1,
                                memes.size,
                            ),
                            Modifier.padding(end = 20.dp),
                        )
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
                                modifier = Modifier.widthIn(min = 240.dp),
                                showContainer = false,
                                offset = DpOffset(x = 16.dp, y = 0.dp),
                            ) {
                                val itemCount = if (currentAlbumId != null) 4 else 3
                                ViewerMenuItem(
                                    0,
                                    itemCount,
                                    stringResource(R.string.library_export),
                                    Icons.Default.FileDownload,
                                    onClick = {
                                        val meme =
                                            memes.getOrNull(pager.currentPage)
                                                ?: return@ViewerMenuItem
                                        secondaryMenuExpanded = false
                                        pendingExportId = meme.id
                                        exportLauncher.launch(meme.fileName)
                                    },
                                )
                                if (!LocalAlternativeDropdownMenus.current)
                                    Spacer(Modifier.height(8.dp))
                                ViewerMenuItem(
                                    1,
                                    itemCount,
                                    stringResource(R.string.library_delete),
                                    Icons.Default.Delete,
                                    onClick = {
                                        secondaryMenuExpanded = false
                                        pendingDelete = memes.getOrNull(pager.currentPage)?.id
                                    },
                                )
                                if (!LocalAlternativeDropdownMenus.current)
                                    Spacer(Modifier.height(8.dp))
                                ViewerMenuItem(
                                    2,
                                    itemCount,
                                    stringResource(R.string.albums_add_memes),
                                    Icons.Default.Collections,
                                    enabled = albums.any { it.id != currentAlbumId },
                                    onClick = {
                                        secondaryMenuExpanded = false
                                        albumPickerVisible = true
                                    },
                                )
                                if (currentAlbumId != null) {
                                    if (!LocalAlternativeDropdownMenus.current)
                                        Spacer(Modifier.height(8.dp))
                                    ViewerMenuItem(
                                        3,
                                        itemCount,
                                        stringResource(R.string.albums_remove_meme),
                                        Icons.Default.Remove,
                                        onClick = {
                                            secondaryMenuExpanded = false
                                            memes.getOrNull(pager.currentPage)?.let { meme ->
                                                viewModel.removeMemesFromAlbum(
                                                    currentAlbumId,
                                                    setOf(meme.id),
                                                )
                                            }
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
}

@Composable
private fun ViewerMenuItem(
    order: Int,
    itemCount: Int,
    title: String,
    icon: ImageVector,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val alternative = LocalAlternativeDropdownMenus.current
    val menuIcon: @Composable () -> Unit = { Icon(icon, contentDescription = null) }
    StaggeredMenuItem(order = itemCount - order - 1, itemCount = itemCount, fromBelow = true) {
        FloatingMenuItemSurface(modifier = Modifier.heightIn(min = 56.dp)) {
            DropdownMenuItem(
                text = { Text(title, style = MaterialTheme.typography.titleSmall) },
                leadingIcon = if (alternative) null else menuIcon,
                trailingIcon = if (alternative) menuIcon else null,
                enabled = enabled,
                onClick = onClick,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            )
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

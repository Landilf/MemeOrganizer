package ru.landilf.memeorganizer.presentation.media

import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import kotlinx.coroutines.CancellationException
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.importing.MediaItem
import ru.landilf.memeorganizer.presentation.common.*
import ru.landilf.memeorganizer.presentation.common.ViewerTransition
import ru.landilf.memeorganizer.presentation.importing.OriginalRemovalDialog
import ru.landilf.memeorganizer.presentation.theme.AppSpacing
import ru.landilf.memeorganizer.presentation.theme.MediaViewerTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MediaBrowser(
    mode: BrowserMode,
    onBack: () -> Unit,
    onPick: (List<String>, Boolean) -> Unit,
    vm: MediaBrowserViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val gallery = mode == BrowserMode.Gallery
    val trash = mode == BrowserMode.Trash
    val originals = mode == BrowserMode.Originals
    var preview by remember { mutableStateOf<MediaItem?>(null) }
    val permissions = rememberBrowserPermissions(mode, vm) { preview = null }
    val access = permissions.access
    var trashAction by remember { mutableStateOf<TrashAction?>(null) }
    val selected = vm.selected
    val selecting = selected.isNotEmpty() || (gallery && vm.busy)
    val folder = vm.folder
    val recentGrid = rememberLazyGridState()
    val albumsGrid = rememberLazyGridState()
    val contentsGrid = key(folder) { rememberLazyGridState() }
    val showTabs = gallery && folder == null
    val pager = rememberPagerState(pageCount = { 2 })
    var retry by remember { mutableIntStateOf(0) }
    val albumRevision = permissions.revision to retry
    var albums by remember(albumRevision) { mutableStateOf<Result<List<MediaItem>>?>(null) }
    var pickerOpen by rememberSaveable { mutableStateOf(false) }
    val fallback =
        rememberLauncherForActivityResult(PickMultipleVisualMedia()) { uris ->
            pickerOpen = false
            if (uris.isEmpty()) onBack()
            else {
                uris.forEach { uri ->
                    runCatching {
                        context.contentResolver.takePersistableUriPermission(
                            uri,
                            android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        )
                    }
                }
                onPick(uris.map { it.toString() }, false)
            }
        }
    fun systemPicker() {
        if (pickerOpen) return
        pickerOpen = true
        try {
            fallback.launch(PickVisualMediaRequest(PickVisualMedia.ImageAndVideo))
        } catch (_: android.content.ActivityNotFoundException) {
            pickerOpen = false
            vm.notice = R.string.media_unavailable
        }
    }
    val export =
        rememberLauncherForActivityResult(
            CreateDocument(selected.values.singleOrNull()?.type ?: "*/*")
        ) { uri ->
            uri?.let(vm::export)
        }

    fun back() {
        when {
            preview != null -> preview = null
            selecting -> vm.clearSelection()
            folder != null -> {
                vm.folder = null
                vm.load(mode)
            }
            else -> onBack()
        }
    }
    BackHandler { back() }
    vm.originals?.let { OriginalRemovalDialog(it, onDone = vm::finished) }
    if (selected.isNotEmpty()) {
        trashAction?.let { action ->
            TrashConfirmation(action, onDismiss = { trashAction = null }) {
                trashAction = null
                vm.trashAction(action == TrashAction.Purge)
            }
        }
    } else LaunchedEffect(Unit) { trashAction = null }
    if (vm.notice != 0) {
        AlertDialog(
            onDismissRequest = { vm.notice = 0 },
            text = { Text(stringResource(vm.notice)) },
            confirmButton = {
                TextButton(onClick = { vm.notice = 0 }) {
                    ButtonLabel(stringResource(R.string.ok_button))
                }
            },
        )
    }

    ViewerTransition(
        preview,
        viewer = { initial ->
            val previewItems = vm.items
            val previewPager =
                if (!originals) {
                    val start = remember(initial) { previewItems.indexOf(initial).coerceAtLeast(0) }
                    rememberPagerState(initialPage = start) { previewItems.size }
                } else null
            val current = previewPager?.let { previewItems.getOrNull(it.currentPage) } ?: initial
            if (
                preview != null &&
                    previewPager != null &&
                    vm.more &&
                    previewPager.currentPage >= previewItems.size - 3
            ) {
                LaunchedEffect(previewItems.size) { vm.nextPage() }
            }

            var controlsVisible by remember(current.uri) { mutableStateOf(true) }
            var interaction by remember { mutableLongStateOf(0L) }
            val toggleControls = { controlsVisible = !controlsVisible }
            MediaViewerTheme(controlsVisible, onInteraction = { interaction++ }) {
                if (previewPager != null) {
                    MediaPager(
                        previewPager,
                        previewItems,
                        key = MediaItem::uri,
                        uri = { Uri.parse(it.uri) },
                        mimeType = MediaItem::type,
                        controlsVisible = controlsVisible,
                        interactionVersion = interaction,
                        onDismiss = { preview = null },
                        onToggleControls = toggleControls,
                    )
                } else {
                    FullMedia(
                        remember(current.uri) { Uri.parse(current.uri) },
                        current.type,
                        Modifier.fillMaxSize(),
                        controlsVisible = controlsVisible,
                        interactionVersion = interaction,
                        onDismiss = { preview = null },
                        onToggleControls = toggleControls,
                    )
                }
                ViewerTopBar(controlsVisible, { preview = null }, current.name) {
                    PreviewCheckbox(current.name, current.uri in selected) { vm.toggle(current) }
                }
            }
        },
    ) {
        Scaffold(
            topBar = { BrowserTopBar(vm, mode, selecting, ::back) },
            bottomBar = {
                AnimatedSelectionBar {
                    BrowserBottomBar(
                        vm,
                        mode,
                        pager,
                        access,
                        selecting,
                        onRestore = { trashAction = TrashAction.Restore },
                        onPurge = { trashAction = TrashAction.Purge },
                        onExport = { export.launch(it) },
                        onPick = { onPick(it, true) },
                    )
                }
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (!access || (!showTabs && vm.error)) {
                    BrowserUnavailable(
                        access = access,
                        onRetry = { if (access) vm.load(mode) else permissions.openSettings() },
                        onSystemPicker = if (gallery) ::systemPicker else null,
                        pickerOpen = pickerOpen,
                    )
                    return@Column
                }
                if (permissions.partial) {
                    TextButton(onClick = { permissions.request() }) {
                        ButtonLabel(stringResource(R.string.media_access))
                    }
                }
                if (showTabs) {
                    HorizontalPager(
                        state = pager,
                        userScrollEnabled = !selecting,
                        // Keep both grids composed so a drag never has to recreate the adjacent
                        // grid.
                        beyondViewportPageCount = 1,
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.Top,
                    ) { page ->
                        val covers = page == 1
                        if (covers) {
                            LaunchedEffect(albumRevision) {
                                if (albums == null) {
                                    albums =
                                        try {
                                            Result.success(vm.readAlbumCovers())
                                        } catch (error: CancellationException) {
                                            throw error
                                        } catch (error: Exception) {
                                            Result.failure(error)
                                        }
                                }
                            }
                        }
                        val failed = if (covers) albums?.isFailure == true else vm.error
                        val rows =
                            if (covers) albums?.getOrNull() else vm.items.takeUnless { vm.loading }
                        when {
                            failed ->
                                BrowserUnavailable(
                                    access = true,
                                    onRetry = { if (covers) retry++ else vm.load(mode) },
                                    onSystemPicker = ::systemPicker,
                                    pickerOpen = pickerOpen,
                                )
                            rows == null -> AppLinearProgressIndicator(Modifier.fillMaxWidth())
                            rows.isEmpty() ->
                                EmptyState(
                                    stringResource(R.string.media_empty),
                                    MaterialTheme.typography.bodyLarge,
                                )
                            covers ->
                                PickerAlbums(
                                    vm,
                                    rows,
                                    albumsGrid,
                                    prefetch = page != pager.settledPage,
                                )
                            else ->
                                BrowserGrid(
                                    vm,
                                    rows,
                                    mode,
                                    recentGrid,
                                    prefetch = page != pager.settledPage,
                                ) {
                                    preview = it
                                }
                        }
                    }
                    return@Column
                }
                AnimatedExpander(vm.loading || (!gallery && vm.busy)) {
                    AppLinearProgressIndicator(Modifier.fillMaxWidth())
                }
                if (vm.loading) {
                    if (mode == BrowserMode.Originals)
                        EmptyState(
                            stringResource(R.string.originals_scanning),
                            MaterialTheme.typography.bodyLarge,
                        )
                    return@Column
                }
                if (!gallery) {
                    val total = remember(vm.items) { vm.items.sumOf { it.bytes } }
                    Text(
                        stringResource(
                            R.string.media_count,
                            vm.items.size,
                            Formatter.formatFileSize(context, total),
                        ),
                        Modifier.padding(AppSpacing.element),
                    )
                    AnimatedSection {
                        if (vm.skipped > 0)
                            Text(stringResource(R.string.originals_skipped, vm.skipped))
                        if (!trash && selected.isNotEmpty()) {
                            val bytes = selected.values.sumOf { it.bytes }
                            Text(
                                stringResource(
                                    R.string.originals_selected,
                                    Formatter.formatFileSize(context, bytes),
                                ),
                                Modifier.padding(horizontal = AppSpacing.element),
                            )
                        }
                    }
                }
                if (vm.items.isEmpty()) {
                    EmptyState(
                        stringResource(
                            when (mode) {
                                BrowserMode.Trash -> R.string.trash_empty
                                BrowserMode.Originals -> R.string.originals_empty
                                BrowserMode.Gallery -> R.string.media_empty
                            }
                        ),
                        MaterialTheme.typography.bodyLarge,
                    )
                } else
                    key(folder) { BrowserGrid(vm, vm.items, mode, contentsGrid) { preview = it } }
            }
        }
    }
}

@Composable
private fun BrowserUnavailable(
    access: Boolean,
    onRetry: () -> Unit,
    onSystemPicker: (() -> Unit)?,
    pickerOpen: Boolean,
) {
    Column(
        modifier =
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(AppSpacing.screen),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text =
                stringResource(
                    if (access) R.string.media_unavailable else R.string.media_access_instructions
                ),
            modifier = Modifier.fillMaxWidth().padding(bottom = AppSpacing.section),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) {
            ButtonLabel(
                stringResource(
                    if (access) R.string.storage_refresh else R.string.dialog_open_settings
                )
            )
        }
        if (onSystemPicker != null) {
            OutlinedButton(
                onClick = onSystemPicker,
                enabled = !pickerOpen,
                modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.element),
            ) {
                ButtonLabel(stringResource(R.string.media_system_picker))
            }
        }
    }
}

private enum class TrashAction {
    Restore,
    Purge,
}

@Composable
private fun TrashConfirmation(action: TrashAction, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val purge = action == TrashAction.Purge
    ConfirmationDialog(
        title = if (purge) R.string.trash_purge else R.string.trash_restore_title,
        message = if (purge) R.string.trash_warning else R.string.trash_restore_message,
        confirmLabel = if (purge) R.string.dialog_delete else R.string.dialog_restore,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

package ru.landilf.memeorganizer.presentation.media

import android.Manifest.permission.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.importing.MediaItem
import ru.landilf.memeorganizer.domain.model.importing.Original
import ru.landilf.memeorganizer.presentation.ALBUM_GRID_COLUMNS
import ru.landilf.memeorganizer.presentation.AlbumCard
import ru.landilf.memeorganizer.presentation.AlbumGrid
import ru.landilf.memeorganizer.presentation.LibraryTab
import ru.landilf.memeorganizer.presentation.common.*
import ru.landilf.memeorganizer.presentation.importing.OriginalRemovalDialog
import ru.landilf.memeorganizer.presentation.theme.AppSpacing
import ru.landilf.memeorganizer.presentation.theme.appTopBarColors

private fun permissions() =
    when {
        Build.VERSION.SDK_INT >= 34 ->
            arrayOf(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO, READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 -> arrayOf(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO)
        else -> arrayOf(READ_EXTERNAL_STORAGE)
    }

private fun Context.mediaGrants() =
    permissions().filterTo(mutableSetOf()) {
        checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }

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
    var grants by
        remember(mode) { mutableStateOf(if (trash) emptySet<String>() else context.mediaGrants()) }
    val access = trash || grants.isNotEmpty()
    var requested by rememberSaveable { mutableStateOf(false) }
    var preview by remember { mutableStateOf<MediaItem?>(null) }
    val previewItems = vm.items
    val previewPager =
        if (!originals && preview != null) {
            val start = remember(preview) { previewItems.indexOf(preview).coerceAtLeast(0) }
            rememberPagerState(initialPage = start) { previewItems.size }
        } else null
    val current = previewPager?.let { previewItems.getOrNull(it.currentPage) } ?: preview
    if (previewPager != null && vm.more && previewPager.currentPage >= previewItems.size - 3) {
        LaunchedEffect(previewItems.size) { vm.nextPage() }
    }
    var purge by remember { mutableStateOf(false) }
    var restore by remember { mutableStateOf(false) }
    val selected = vm.selected
    val selecting = selected.isNotEmpty() || (gallery && vm.busy)
    val selectionCount =
        if (vm.selectedAlbums.isNotEmpty()) vm.selectedAlbums.size else selected.size
    val folder = vm.folder
    val recentGrid = rememberLazyGridState()
    val albumsGrid = rememberLazyGridState()
    val contentsGrid = key(folder) { rememberLazyGridState() }
    val showTabs = gallery && folder == null
    val pager = rememberPagerState(pageCount = { 2 })
    var albumRevision by remember { mutableIntStateOf(0) }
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
    fun refreshAccess(force: Boolean = false) {
        val current = context.mediaGrants()
        if (!force && current == grants) return
        albumRevision++
        grants = current
        preview = null
        vm.clearSelection()
        if (current.isNotEmpty()) vm.load(mode)
    }

    if (!trash) {
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refreshAccess() }
    }
    val request =
        rememberLauncherForActivityResult(RequestMultiplePermissions()) {
            refreshAccess(force = true)
        }
    val settings = rememberLauncherForActivityResult(StartActivityForResult()) { refreshAccess() }
    fun openPermissions() {
        val intent =
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null),
            )
        try {
            settings.launch(intent)
        } catch (_: android.content.ActivityNotFoundException) {
            request.launch(permissions())
        }
    }
    val export =
        rememberLauncherForActivityResult(
            CreateDocument(selected.values.singleOrNull()?.type ?: "*/*")
        ) { uri ->
            uri?.let(vm::export)
        }

    LaunchedEffect(mode) {
        if (access && (vm.loading || vm.error)) vm.load(mode)
        else if (!access && !requested) {
            requested = true
            request.launch(permissions())
        }
    }

    fun back() {
        when {
            preview != null -> preview = null
            !originals && selecting -> vm.clearSelection()
            folder != null -> {
                vm.folder = null
                vm.load(mode)
            }
            selected.isNotEmpty() -> selected.clear()
            else -> onBack()
        }
    }
    BackHandler { back() }
    vm.originals?.let { OriginalRemovalDialog(it, onDone = vm::finished) }
    if (restore && selected.isNotEmpty()) {
        ConfirmationDialog(
            title = R.string.trash_restore_title,
            message = R.string.trash_restore_message,
            confirmLabel = R.string.dialog_restore,
            onConfirm = {
                restore = false
                vm.trashAction(false)
            },
            onDismiss = { restore = false },
        )
    }
    if (purge && selected.isNotEmpty()) {
        ConfirmationDialog(
            title = R.string.trash_purge,
            message = R.string.trash_warning,
            confirmLabel = R.string.dialog_delete,
            onConfirm = {
                purge = false
                vm.trashAction(true)
            },
            onDismiss = { purge = false },
        )
    }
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

    Scaffold(
        topBar = {
            Box {
                if (!originals && selecting && preview == null) {
                    CenterAlignedTopAppBar(
                        colors = appTopBarColors(),
                        navigationIcon = { CancelSelectionButton { back() } },
                        title = {
                            Text(
                                if (selectionCount > 0)
                                    stringResource(R.string.import_selected_count, selectionCount)
                                else folder?.folder ?: stringResource(mode.title),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                } else
                    TopAppBar(
                        colors = appTopBarColors(),
                        navigationIcon = { BackButton { back() } },
                        title = {
                            Text(
                                current?.name ?: folder?.folder ?: stringResource(mode.title),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        actions = {
                            if (!originals && current != null) {
                                PreviewCheckbox(current.name, current.uri in selected) {
                                    vm.toggle(current)
                                }
                            }
                            if (
                                originals &&
                                    preview == null &&
                                    access &&
                                    !vm.error &&
                                    vm.items.isNotEmpty()
                            ) {
                                IconButton(
                                    enabled = !vm.busy,
                                    onClick = {
                                        if (selected.size == vm.items.size) selected.clear()
                                        else vm.items.forEach { selected[it.uri] = it }
                                    },
                                ) {
                                    Icon(
                                        Icons.Default.SelectAll,
                                        stringResource(
                                            if (selected.size == vm.items.size)
                                                R.string.cancel_selection
                                            else R.string.import_select_all
                                        ),
                                    )
                                }
                            }
                        },
                    )
                if (gallery && vm.busy) {
                    var visible by remember { mutableStateOf(false) }
                    LaunchedEffect(Unit) {
                        delay(200)
                        visible = true
                    }
                    if (visible) {
                        AppLinearProgressIndicator(
                            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        )
                    }
                }
            }
        },
        bottomBar = {
            if (showTabs && access && preview == null && !selecting) GalleryTabs(pager)
            else if (selecting && preview == null) {
                NavigationBar {
                    if (!originals && (!showTabs || pager.currentPage == 0)) {
                        SelectionAction(
                            stringResource(R.string.import_select_all),
                            Icons.Default.SelectAll,
                            onClick = {
                                if (trash) vm.items.forEach { selected[it.uri] = it }
                                else vm.selectGroup(folder?.album)
                            },
                            enabled = access && !vm.error && !vm.busy && vm.items.isNotEmpty(),
                        )
                    }
                    if (trash) {
                        SelectionAction(
                            stringResource(R.string.dialog_restore),
                            Icons.Default.Restore,
                            { restore = true },
                            !vm.busy,
                        )
                        SelectionAction(
                            stringResource(R.string.library_export),
                            Icons.Default.Save,
                            {
                                selected.values.singleOrNull()?.let {
                                    vm.exportId = it.trashId
                                    export.launch(it.name)
                                }
                            },
                            !vm.busy && selected.size == 1,
                        )
                    }
                    SelectionAction(
                        when {
                            gallery -> stringResource(R.string.import_confirm)
                            trash -> stringResource(R.string.dialog_delete)
                            else -> stringResource(R.string.dialog_delete) + " (${selected.size})"
                        },
                        if (gallery) Icons.Default.Check else Icons.Default.Delete,
                        {
                            when {
                                gallery -> onPick(selected.keys.toList(), true)
                                trash -> purge = true
                                else ->
                                    vm.originals =
                                        selected.values.map {
                                            Original(it.uri, requireNotNull(it.hash))
                                        }
                            }
                        },
                        !vm.busy && selected.isNotEmpty(),
                    )
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (previewPager != null) {
                MediaPager(
                    previewPager,
                    previewItems,
                    key = MediaItem::uri,
                    uri = { Uri.parse(it.uri) },
                    mimeType = MediaItem::type,
                ) {
                    preview = null
                }
                return@Column
            }
            if (current != null) {
                FullMedia(
                    remember(current.uri) { Uri.parse(current.uri) },
                    current.type,
                    Modifier.fillMaxSize(),
                    autoHideEnabled = false,
                    onToggleControls = { preview = null },
                )
                return@Column
            }
            if (!access || (!showTabs && vm.error)) {
                BrowserUnavailable(
                    access = access,
                    onRetry = { if (access) vm.load(mode) else openPermissions() },
                    onSystemPicker = if (gallery) ::systemPicker else null,
                    pickerOpen = pickerOpen,
                )
                return@Column
            }
            if (
                !trash &&
                    Build.VERSION.SDK_INT >= 34 &&
                    READ_MEDIA_VISUAL_USER_SELECTED in grants &&
                    (READ_MEDIA_IMAGES !in grants || READ_MEDIA_VIDEO !in grants)
            ) {
                TextButton(onClick = { request.launch(permissions()) }) {
                    ButtonLabel(stringResource(R.string.media_access))
                }
            }
            if (showTabs) {
                HorizontalPager(
                    state = pager,
                    userScrollEnabled = !selecting,
                    // Keep both grids composed so a drag never has to recreate the adjacent grid.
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
                                onRetry = { if (covers) albumRevision++ else vm.load(mode) },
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
                            PickerAlbums(vm, rows, albumsGrid, prefetch = page != pager.settledPage)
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
            if (vm.loading || (!gallery && vm.busy)) {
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
                if (vm.skipped > 0) Text(stringResource(R.string.originals_skipped, vm.skipped))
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
            } else key(folder) { BrowserGrid(vm, vm.items, mode, contentsGrid) { preview = it } }
        }
    }
}

@Composable
private fun GalleryTabs(pager: PagerState) {
    val scope = rememberCoroutineScope()
    NavigationBar {
        LibraryTab(R.string.media_recent, Icons.Default.History, pager.currentPage == 0) {
            scope.launch { pager.animateScrollToPage(0) }
        }
        LibraryTab(R.string.navigation_albums, Icons.Default.Collections, pager.currentPage == 1) {
            scope.launch { pager.animateScrollToPage(1) }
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

@Composable
private fun PickerAlbums(
    vm: MediaBrowserViewModel,
    covers: List<MediaItem>,
    state: LazyGridState,
    prefetch: Boolean,
) {
    val selected = vm.selectedAlbums
    val spacing = with(LocalDensity.current) { AppSpacing.subsection.roundToPx() }
    var size by remember { mutableIntStateOf(0) }
    AlbumGrid(
        state,
        Modifier.onSizeChanged { size = pickerThumbnailSize(it.width, spacing, ALBUM_GRID_COLUMNS) },
    ) {
        items(covers, key = { it.album }) { item ->
            AlbumCard(
                name = item.folder,
                itemCount = item.albumSize,
                selected = item.album in selected,
                selecting = selected.isNotEmpty() || vm.busy,
                onOpen = {
                    if (!vm.busy) {
                        vm.folder = item
                        vm.load(BrowserMode.Gallery)
                    }
                },
                onToggle = { vm.selectGroup(item.album, toggle = true) },
            ) {
                if (size > 0) {
                    val uri = remember(item.uri) { Uri.parse(item.uri) }
                    PickerThumbnail(uri, item.type, size, prefetch, Modifier.fillMaxSize())
                }
            }
        }
    }
}

@Composable
private fun BrowserGrid(
    vm: MediaBrowserViewModel,
    rows: List<MediaItem>,
    mode: BrowserMode,
    gridState: LazyGridState,
    prefetch: Boolean = false,
    preview: (MediaItem) -> Unit,
) {
    val sections =
        if (mode == BrowserMode.Originals) {
            remember(rows) { mapOf("" to rows) }
        } else {
            val grouped by
                produceState<Map<String, List<MediaItem>>>(emptyMap(), rows) {
                    value =
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                            val date =
                                DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                                    .withZone(ZoneId.systemDefault())
                            rows.groupBy { date.format(Instant.ofEpochMilli(it.time)) }
                        }
                }
            grouped
        }
    val gallery = mode == BrowserMode.Gallery
    val spacing = with(LocalDensity.current) { AppSpacing.mediaGrid.roundToPx() }
    var size by remember { mutableIntStateOf(0) }
    val gridModifier =
        if (gallery) Modifier.onSizeChanged { size = pickerThumbnailSize(it.width, spacing) }
        else Modifier
    val selecting = vm.selected.isNotEmpty()
    MediaGrid(modifier = gridModifier, state = gridState) {
        sections.forEach { (day, rows) ->
            if (day.isNotEmpty())
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        day,
                        Modifier.padding(AppSpacing.element),
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
            items(rows, key = { it.uri }) { item ->
                val checked = item.uri in vm.selected
                val open = { if (mode == BrowserMode.Originals || !vm.busy) preview(item) }
                val toggle = { vm.toggle(item) }
                val tapToSelect = mode == BrowserMode.Originals || selecting
                Column(
                    Modifier.fillMaxWidth()
                        .semantics {
                            contentDescription = item.name
                            selected = checked
                        }
                        .combinedClickable(
                            onClick = if (tapToSelect) toggle else open,
                            onLongClick = if (tapToSelect) open else toggle,
                        )
                ) {
                    Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                        val uri = remember(item.uri) { Uri.parse(item.uri) }
                        if (!gallery) MediaThumbnail(uri, item.type, Modifier.fillMaxSize())
                        else if (size > 0) {
                            PickerThumbnail(uri, item.type, size, prefetch, Modifier.fillMaxSize())
                        }
                        if (mode != BrowserMode.Originals && checked) {
                            SelectionIndicator()
                        } else if (checked) {
                            Surface(
                                modifier =
                                    Modifier.align(Alignment.TopEnd).padding(AppSpacing.caption),
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.primary,
                            ) {
                                Icon(Icons.Default.Check, null)
                            }
                        }
                    }
                    if (mode == BrowserMode.Originals) {
                        val label = listOf(item.folder, item.name).joinToString("/")
                        Text(
                            label,
                            Modifier.padding(AppSpacing.caption),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
        if (vm.more && sections.values.sumOf { it.size } == rows.size)
            item(span = { GridItemSpan(maxLineSpan) }) {
                LaunchedEffect(vm.items.size) { vm.nextPage() }
                AppLinearProgressIndicator(Modifier.fillMaxWidth())
            }
    }
}

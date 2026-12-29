package ru.landilf.memeorganizer.presentation.media

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.importing.MediaItem
import ru.landilf.memeorganizer.domain.model.importing.Original
import ru.landilf.memeorganizer.presentation.LibraryTab
import ru.landilf.memeorganizer.presentation.common.*
import ru.landilf.memeorganizer.presentation.theme.appTopBarColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrowserTopBar(
    vm: MediaBrowserViewModel,
    mode: BrowserMode,
    current: MediaItem?,
    access: Boolean,
    selecting: Boolean,
    back: () -> Unit,
) {
    val selected = vm.selected
    val gallery = mode == BrowserMode.Gallery
    val originals = mode == BrowserMode.Originals
    val folder = vm.folder
    val selectionCount =
        if (vm.selectedAlbums.isNotEmpty()) vm.selectedAlbums.size else selected.size
    Box {
        if (!originals && selecting && current == null) {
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
                        originals && current == null && access && !vm.error && vm.items.isNotEmpty()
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
                                    if (selected.size == vm.items.size) R.string.cancel_selection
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
                AppLinearProgressIndicator(Modifier.align(Alignment.BottomCenter).fillMaxWidth())
            }
        }
    }
}

@Composable
internal fun BrowserBottomBar(
    vm: MediaBrowserViewModel,
    mode: BrowserMode,
    pager: PagerState,
    access: Boolean,
    selecting: Boolean,
    onRestore: () -> Unit,
    onPurge: () -> Unit,
    onExport: (String) -> Unit,
    onPick: (List<String>) -> Unit,
) {
    val selected = vm.selected
    val gallery = mode == BrowserMode.Gallery
    val originals = mode == BrowserMode.Originals
    val folder = vm.folder
    val trash = mode == BrowserMode.Trash
    val showTabs = gallery && folder == null
    if (showTabs && access && !selecting) GalleryTabs(pager)
    else if (selecting) {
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
                    onRestore,
                    !vm.busy,
                )
                SelectionAction(
                    stringResource(R.string.library_export),
                    Icons.Default.Save,
                    {
                        selected.values.singleOrNull()?.let {
                            vm.exportId = it.trashId
                            onExport(it.name)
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
                        gallery -> onPick(selected.keys.toList())
                        trash -> onPurge()
                        else ->
                            vm.originals =
                                selected.values.map { Original(it.uri, requireNotNull(it.hash)) }
                    }
                },
                !vm.busy && selected.isNotEmpty(),
            )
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

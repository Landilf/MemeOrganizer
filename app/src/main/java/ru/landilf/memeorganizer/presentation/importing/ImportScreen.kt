package ru.landilf.memeorganizer.presentation.importing

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.*
import androidx.compose.material3.NavigationBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.meme.MemeDetails
import ru.landilf.memeorganizer.presentation.common.AppLinearProgressIndicator as LinearProgressIndicator
import ru.landilf.memeorganizer.presentation.common.CancelSelectionButton
import ru.landilf.memeorganizer.presentation.common.ConfirmationDialog
import ru.landilf.memeorganizer.presentation.common.FullMedia
import ru.landilf.memeorganizer.presentation.common.MediaThumbnail
import ru.landilf.memeorganizer.presentation.common.SelectionAction
import ru.landilf.memeorganizer.presentation.common.observeViewerInteractions
import ru.landilf.memeorganizer.presentation.library.MemeDetailsEditorDialog
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ImportScreen(state: ImportUiState, viewModel: ImportViewModel, onClose: () -> Unit) {
    var confirmCancel by rememberSaveable { mutableStateOf(false) }
    var fullScreenSource by rememberSaveable { mutableStateOf<String?>(null) }
    var viewerControlsVisible by rememberSaveable { mutableStateOf(true) }
    var viewerInteraction by remember { mutableLongStateOf(0L) }
    var pendingRemoval by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var editingSource by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    fun back() {
        when {
            state.importing -> Unit
            fullScreenSource != null -> fullScreenSource = null
            state.selected.isNotEmpty() -> viewModel.clearSelection()
            else -> confirmCancel = true
        }
    }
    BackHandler { back() }
    LaunchedEffect(state.sources, state.importing, state.summary) {
        if (state.sources.isEmpty() && !state.importing) onClose()
    }
    if (state.sources.isNotEmpty() && !state.importing) {
        state.summary?.let { ImportSummaryDialog(it, viewModel::clearSummary) }
    }
    if (confirmCancel) {
        ConfirmationDialog(
            title = R.string.import_cancel_confirmation_title,
            message = R.string.import_cancel_confirmation_message,
            confirmLabel = R.string.dialog_cancel_import,
            dismissLabel = R.string.dialog_continue,
            onConfirm = {
                confirmCancel = false
                viewModel.setSources(emptyList())
            },
            onDismiss = { confirmCancel = false },
        )
    }
    if (pendingRemoval.isNotEmpty()) {
        ConfirmationDialog(
            title = {
                Text(
                    if (pendingRemoval.size == 1) {
                        stringResource(R.string.import_remove_confirmation_title)
                    } else {
                        stringResource(
                            R.string.import_remove_multiple_confirmation_title,
                            pendingRemoval.size,
                        )
                    }
                )
            },
            message = { Text(stringResource(R.string.import_remove_confirmation_message)) },
            confirmLabel = R.string.dialog_remove,
            onConfirm = {
                val removed = pendingRemoval.toSet()
                if (fullScreenSource != null) {
                    val current = state.sources.indexOf(fullScreenSource).coerceAtLeast(0)
                    val remaining = state.sources.filterNot { it in removed }
                    fullScreenSource =
                        remaining.getOrNull(current.coerceAtMost(remaining.lastIndex))
                }
                viewModel.remove(removed)
                pendingRemoval = emptyList()
            },
            onDismiss = { pendingRemoval = emptyList() },
        )
    }
    editingSource?.let { source ->
        val savedDetails = state.detailsBySource[source] ?: MemeDetails("", emptyList())
        var draftDetails by rememberSaveable(
            source,
            stateSaver = androidx.compose.runtime.saveable.Saver<MemeDetails, ArrayList<String>>(
                save = { ArrayList(listOf(it.description) + it.tags) },
                restore = { MemeDetails(it.first(), it.drop(1)) },
            ),
        ) { mutableStateOf(savedDetails) }
        MemeDetailsEditorDialog(
            editorKey = "import:$source",
            description = draftDetails.description,
            tags = draftDetails.tags,
            original = savedDetails,
            suggestions = tags,
            onDescription = { description ->
                draftDetails = draftDetails.copy(description = description)
            },
            onTags = { newTags -> draftDetails = draftDetails.copy(tags = newTags) },
            onSave = {
                viewModel.updateDetails(source, draftDetails)
                editingSource = null
            },
            onClose = { editingSource = null },
        )
    }
    if (fullScreenSource != null && state.sources.isNotEmpty()) {
        val start = state.sources.indexOf(fullScreenSource).coerceAtLeast(0)
        val pager = rememberPagerState(initialPage = start, pageCount = { state.sources.size })
        Scaffold { padding ->
            Box(
                Modifier.fillMaxSize().padding(padding).observeViewerInteractions {
                    viewerInteraction++
                }
            ) {
                HorizontalPager(pager, Modifier.fillMaxSize(), key = { state.sources[it] }) { page
                    ->
                    val uri = state.sources[page].toUri()
                    val mime by
                        produceState<String?>(null, uri) {
                            value =
                                withContext(Dispatchers.IO) {
                                    runCatching { context.contentResolver.getType(uri) }.getOrNull()
                                        ?: "application/octet-stream"
                                }
                        }
                    if (mime != null)
                        FullMedia(
                            uri,
                            mime,
                            Modifier.fillMaxSize(),
                            active = page == pager.settledPage,
                            controlsVisible = viewerControlsVisible,
                            interactionVersion = viewerInteraction,
                            autoHideEnabled = editingSource == null && pendingRemoval.isEmpty(),
                            onToggleControls = { viewerControlsVisible = !viewerControlsVisible },
                        )
                }
                if (viewerControlsVisible) {
                    TopAppBar(
                        modifier = Modifier.align(Alignment.TopCenter),
                        windowInsets = WindowInsets(0, 0, 0, 0),
                        title = {},
                        actions = {
                            Text(
                                stringResource(
                                    R.string.media_viewer_position,
                                    pager.currentPage + 1,
                                    state.sources.size,
                                ),
                                Modifier.padding(end = 20.dp),
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = { fullScreenSource = null }) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    stringResource(R.string.back_button),
                                )
                            }
                        },
                    )
                    BottomAppBar(
                        modifier = Modifier.align(Alignment.BottomCenter),
                        windowInsets = WindowInsets(0, 0, 0, 0),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            IconButton(
                                onClick = { editingSource = state.sources[pager.currentPage] }
                            ) {
                                Icon(Icons.Default.Edit, stringResource(R.string.edit_title))
                            }
                            IconButton(
                                onClick = {
                                    val current = pager.currentPage.coerceIn(state.sources.indices)
                                    fullScreenSource = state.sources[current]
                                    pendingRemoval = listOf(state.sources[current])
                                }
                            ) {
                                Icon(Icons.Default.Delete, stringResource(R.string.import_remove))
                            }
                        }
                    }
                }
            }
        }
        return
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    if (state.selected.isNotEmpty() && !state.importing) {
                        CancelSelectionButton(onClick = viewModel::clearSelection)
                    } else {
                        TextButton(onClick = { if (!state.importing) confirmCancel = true }) {
                            Text(stringResource(R.string.cancel_button))
                        }
                    }
                },
                actions = {
                    Text(
                        if (state.selected.isEmpty())
                            stringResource(R.string.import_file_count, state.sources.size)
                        else stringResource(R.string.import_selected_count, state.selected.size),
                        Modifier.padding(end = 20.dp),
                    )
                },
            )
        },
        bottomBar = {
            if (state.selected.isNotEmpty() && !state.importing)
                NavigationBar {
                    SelectionAction(
                        stringResource(R.string.import_select_all),
                        Icons.Default.SelectAll,
                        onClick = viewModel::selectAll,
                    )
                    SelectionAction(
                        stringResource(R.string.import_delete),
                        Icons.Default.Delete,
                        onClick = { pendingRemoval = state.selected.toList() },
                    )
                }
        },
        floatingActionButton = {
            if (state.selected.isEmpty() && !state.importing && state.sources.isNotEmpty()) {
                FloatingActionButton(onClick = viewModel::startImport) {
                    Icon(Icons.Default.Check, stringResource(R.string.import_confirm))
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (state.importing) {
                LinearProgressIndicator(
                    progress = {
                        if (state.total == 0) 0f else state.completed.toFloat() / state.total
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(R.string.import_progress, state.completed, state.total),
                    modifier = Modifier.padding(AppSpacing.subsection),
                )
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(state.sources, key = { it }) { source ->
                    val uri = remember(source) { source.toUri() }
                    val mime by
                        produceState<String?>(null, uri) {
                            value =
                                withContext(Dispatchers.IO) {
                                    runCatching { context.contentResolver.getType(uri) }.getOrNull()
                                        ?: "application/octet-stream"
                                }
                        }
                    Box(
                        Modifier.aspectRatio(1f)
                            .combinedClickable(
                                enabled = !state.importing,
                                onLongClick = { viewModel.toggle(source) },
                                onClick = {
                                    if (state.selected.isNotEmpty()) viewModel.toggle(source)
                                    else fullScreenSource = source
                                },
                            )
                    ) {
                        if (mime != null) MediaThumbnail(uri, mime, Modifier.fillMaxSize())
                        if (source in state.selected)
                            Checkbox(
                                checked = true,
                                onCheckedChange = { viewModel.toggle(source) },
                                modifier = Modifier.align(Alignment.TopEnd),
                            )
                    }
                }
            }
        }
    }
}

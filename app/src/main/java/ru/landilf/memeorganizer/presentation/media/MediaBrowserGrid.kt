package ru.landilf.memeorganizer.presentation.media

import android.net.Uri
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import ru.landilf.memeorganizer.domain.model.importing.MediaItem
import ru.landilf.memeorganizer.presentation.ALBUM_GRID_COLUMNS
import ru.landilf.memeorganizer.presentation.AlbumCard
import ru.landilf.memeorganizer.presentation.AlbumGrid
import ru.landilf.memeorganizer.presentation.common.*
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

@Composable
internal fun PickerAlbums(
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
internal fun BrowserGrid(
    vm: MediaBrowserViewModel,
    rows: List<MediaItem>,
    mode: BrowserMode,
    gridState: LazyGridState,
    prefetch: Boolean = false,
    preview: (MediaItem) -> Unit,
) {
    val sections =
        if (mode == BrowserMode.Gallery) {
            remember(vm, rows) { vm.galleryDays.associate { it.label to it.items } }
        } else if (mode == BrowserMode.Originals) {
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
        if (vm.more)
            item(span = { GridItemSpan(maxLineSpan) }) {
                LaunchedEffect(vm.items.size) { vm.nextPage() }
                AppLinearProgressIndicator(Modifier.fillMaxWidth())
            }
    }
}

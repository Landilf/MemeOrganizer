package ru.landilf.memeorganizer.presentation

import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingStatus
import ru.landilf.memeorganizer.domain.model.settings.LibrarySort
import ru.landilf.memeorganizer.domain.model.settings.SortDirection
import ru.landilf.memeorganizer.presentation.common.DROPDOWN_MENU_ANIMATION_DURATION_MILLIS
import ru.landilf.memeorganizer.presentation.common.MediaIndexingBadge
import ru.landilf.memeorganizer.presentation.common.MediaThumbnail
import ru.landilf.memeorganizer.presentation.common.SelectionIndicator
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

internal val LibrarySort.label: Int
    get() =
        when (this) {
            LibrarySort.AddedAt -> R.string.library_sort_added_at
            LibrarySort.UsageCount -> R.string.library_sort_usage_count
            LibrarySort.MediaType -> R.string.library_sort_media_type
        }

internal fun SortDirection.next(): SortDirection =
    when (this) {
        SortDirection.Ascending -> SortDirection.Descending
        SortDirection.Descending -> SortDirection.Ascending
    }

@Composable
internal fun SortDirectionIcon(direction: SortDirection) {
    var previousDirection by remember { mutableStateOf(direction) }
    var targetRotation by remember {
        mutableFloatStateOf(if (direction == SortDirection.Descending) 0f else 180f)
    }
    val rotationDegrees = remember {
        Animatable(if (direction == SortDirection.Descending) 0f else 180f)
    }

    LaunchedEffect(direction) {
        if (direction != previousDirection) {
            previousDirection = direction
            targetRotation += 180f
            rotationDegrees.animateTo(
                targetValue = targetRotation,
                animationSpec = tween(DROPDOWN_MENU_ANIMATION_DURATION_MILLIS),
            )
        }
    }

    Icon(
        imageVector = Icons.Default.ArrowDownward,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.graphicsLayer { rotationZ = rotationDegrees.value },
    )
}

@Composable
internal fun AlbumGridItem(
    name: String,
    itemCount: Int,
    cover: Meme?,
    hideFromHome: Boolean = false,
    selected: Boolean,
    selecting: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
) {
    val context = LocalContext.current
    AlbumCard(name, itemCount, selected, selecting, onOpen, onToggle) {
        if (cover != null) {
            MediaThumbnail(
                uri = Uri.fromFile(File(context.filesDir, "memes/${cover.storedFileName}")),
                mimeType = cover.mimeType,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                Icons.Default.Collections,
                contentDescription = null,
                modifier = Modifier.align(Alignment.Center).size(48.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        if (hideFromHome) {
            Surface(
                modifier = Modifier.align(Alignment.TopEnd).padding(AppSpacing.element),
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Icon(
                    Icons.Default.VisibilityOff,
                    tint = MaterialTheme.colorScheme.primary,
                    contentDescription = stringResource(R.string.albums_hidden_from_home),
                    modifier = Modifier.padding(AppSpacing.caption).size(18.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AlbumCard(
    name: String,
    itemCount: Int,
    selected: Boolean,
    selecting: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    cover: @Composable BoxScope.() -> Unit,
) {
    Card(
        border =
            if (selected)
                androidx.compose.foundation.BorderStroke(3.dp, MaterialTheme.colorScheme.primary)
            else null,
        modifier =
            Modifier.fillMaxWidth()
                .semantics { this.selected = selected }
                .combinedClickable(
                    onClick = if (selecting) onToggle else onOpen,
                    onLongClick = { if (!selecting) onToggle() },
                ),
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
            cover()
            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Row(
                    Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier =
                            Modifier.weight(1f)
                                .basicMarquee(
                                    iterations = Int.MAX_VALUE,
                                    initialDelayMillis = 2500,
                                    repeatDelayMillis = 2500,
                                    velocity = 30.dp,
                                ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        stringResource(R.string.import_file_count, itemCount),
                        modifier = Modifier.padding(start = AppSpacing.caption),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
internal fun LibraryMemeTile(
    meme: Meme,
    selection: MemeSelection,
    status: MediaIndexingStatus?,
    onIndexingFailure: (Long) -> Unit,
    open: () -> Unit,
) {
    val checked = meme.id in selection.ids
    val onHold = { selection.hold(meme.id, open) }
    Box(
        Modifier.fillMaxWidth()
            .aspectRatio(1f)
            .semantics { selected = checked }
            .combinedClickable(onClick = { selection.tap(meme.id, open) }, onLongClick = onHold)
    ) {
        MediaThumbnail(
            Uri.fromFile(File(LocalContext.current.filesDir, "memes/${meme.storedFileName}")),
            meme.mimeType,
            Modifier.fillMaxSize(),
        )
        MediaIndexingBadge(
            onLongClick = onHold,
            status = status,
            modifier = Modifier.align(Alignment.BottomEnd).padding(AppSpacing.mediaGrid),
            onClick =
                if (status == MediaIndexingStatus.Failed) {
                    { onIndexingFailure(meme.id) }
                } else null,
        )
        if (checked) SelectionIndicator()
    }
}

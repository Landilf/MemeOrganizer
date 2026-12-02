package ru.landilf.memeorganizer.presentation

import androidx.compose.foundation.layout.*
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.material3.*
import ru.landilf.memeorganizer.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import java.io.File
import ru.landilf.memeorganizer.presentation.common.MediaThumbnail
import ru.landilf.memeorganizer.presentation.common.DROPDOWN_MENU_ANIMATION_DURATION_MILLIS
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.model.meme.MemeMediaType
import ru.landilf.memeorganizer.domain.model.settings.LibrarySort
import ru.landilf.memeorganizer.domain.model.settings.SortDirection

internal fun List<Meme>.sortedByPreference(
    sort: LibrarySort,
    direction: SortDirection
): List<Meme> {
    val defaultOrder = when (sort) {
        LibrarySort.AddedAt -> sortedWith(
            compareByDescending<Meme> { it.addedAt }.thenByDescending { it.id }
        )
        LibrarySort.UsageCount -> sortedWith(
            compareByDescending<Meme> { it.usageCount }
                .thenByDescending { it.lastUsedAt }
                .thenByDescending { it.addedAt }
        )
        LibrarySort.MediaType -> sortedWith(
            compareBy<Meme> { it.mediaType.sortOrder }.thenByDescending { it.addedAt }
        )
    }
    return if (direction == SortDirection.Ascending) defaultOrder.reversed() else defaultOrder
}

private val MemeMediaType.sortOrder: Int
    get() = when (this) {
        MemeMediaType.Image -> 0
        MemeMediaType.Gif -> 1
        MemeMediaType.Video -> 2
    }

internal val LibrarySort.label: Int
    get() = when (this) {
        LibrarySort.AddedAt -> R.string.library_sort_added_at
        LibrarySort.UsageCount -> R.string.library_sort_usage_count
        LibrarySort.MediaType -> R.string.library_sort_media_type
    }

internal fun SortDirection.next(): SortDirection = when (this) {
    SortDirection.Ascending -> SortDirection.Descending
    SortDirection.Descending -> SortDirection.Ascending
}

@Composable
internal fun SortDirectionIcon(
    direction: SortDirection
) {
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
                animationSpec = tween(DROPDOWN_MENU_ANIMATION_DURATION_MILLIS)
            )
        }
    }

    Icon(
        imageVector = Icons.Default.ArrowDownward,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.graphicsLayer { rotationZ = rotationDegrees.value }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AlbumGridItem(
    name: String,
    cover: Meme?,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    selected: Boolean = false
) {
    val context = LocalContext.current
    Card(
        border = if (selected) androidx.compose.foundation.BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier.fillMaxWidth().combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick
        )
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
            if (cover != null) {
                MediaThumbnail(
                    uri = Uri.fromFile(File(context.filesDir, "memes/${cover.storedFileName}")),
                    mimeType = cover.mimeType,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    Icons.Default.Collections,
                    contentDescription = null,
                    modifier = Modifier.align(Alignment.Center).size(48.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                contentColor = MaterialTheme.colorScheme.onSurface
            ) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

package ru.landilf.memeorganizer.presentation.media

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.core.net.toUri
import ru.landilf.memeorganizer.domain.model.importing.MediaItem
import ru.landilf.memeorganizer.presentation.common.*
import ru.landilf.memeorganizer.presentation.theme.MediaViewerTheme

private const val PREFETCH_REMAINING_ITEMS = 3

@Composable
internal fun MediaBrowserPreview(
    vm: MediaBrowserViewModel,
    initial: MediaItem,
    originals: Boolean,
    active: Boolean,
    onDismiss: () -> Unit,
) {
    val previewItems = vm.items
    val previewPager =
        if (!originals) {
            val start = remember(initial) { previewItems.indexOf(initial).coerceAtLeast(0) }
            rememberPagerState(initialPage = start) { previewItems.size }
        } else null
    val current = previewPager?.let { previewItems.getOrNull(it.currentPage) } ?: initial
    if (
        active &&
            previewPager != null &&
            vm.more &&
            previewPager.currentPage >= previewItems.size - PREFETCH_REMAINING_ITEMS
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
                uri = { it.uri.toUri() },
                mimeType = MediaItem::type,
                controlsVisible = controlsVisible,
                interactionVersion = interaction,
                onDismiss = onDismiss,
                onToggleControls = toggleControls,
            )
        } else {
            FullMedia(
                remember(current.uri) { current.uri.toUri() },
                current.type,
                Modifier.fillMaxSize(),
                controlsVisible = controlsVisible,
                interactionVersion = interaction,
                onDismiss = onDismiss,
                onToggleControls = toggleControls,
            )
        }
        ViewerTopBar(controlsVisible, onDismiss, current.name) {
            PreviewCheckbox(current.name, current.uri in vm.selected) { vm.toggle(current) }
        }
    }
}

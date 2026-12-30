package ru.landilf.memeorganizer.presentation.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import ru.landilf.memeorganizer.presentation.common.LocalViewerMotion
import ru.landilf.memeorganizer.presentation.common.observeViewerInteractions
import ru.landilf.memeorganizer.presentation.common.viewerBackgroundAlpha
import ru.landilf.memeorganizer.presentation.common.viewerSystemBars

// Navigation transitions can briefly keep two viewers in composition.
internal val LocalMediaViewerCount = staticCompositionLocalOf<MutableIntState?> { null }

@Composable
internal fun MediaViewerTheme(
    controlsVisible: Boolean,
    onInteraction: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val viewers = LocalMediaViewerCount.current
    if (viewers != null) {
        DisposableEffect(viewers) {
            viewers.intValue++
            onDispose { viewers.intValue-- }
        }
    }
    MemeOrganizerTheme(darkTheme = true) {
        val motion = LocalViewerMotion.current
        val background = MaterialTheme.colorScheme.background
        Box(
            Modifier.fillMaxSize()
                .drawBehind {
                    drawRect(background, alpha = viewerBackgroundAlpha(motion.offset, size.height))
                }
                .viewerSystemBars(controlsVisible && !motion.dismissing)
                .safeDrawingPadding()
                .observeViewerInteractions(onInteraction),
            content = content,
        )
    }
}

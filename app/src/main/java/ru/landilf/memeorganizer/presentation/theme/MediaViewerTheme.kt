package ru.landilf.memeorganizer.presentation.theme

import androidx.compose.foundation.background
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
import ru.landilf.memeorganizer.presentation.common.observeViewerInteractions

// Navigation transitions can briefly keep two viewers in composition.
internal val LocalMediaViewerCount = staticCompositionLocalOf<MutableIntState?> { null }

@Composable
internal fun MediaViewerTheme(onInteraction: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val viewers = LocalMediaViewerCount.current
    if (viewers != null) {
        DisposableEffect(viewers) {
            viewers.intValue++
            onDispose { viewers.intValue-- }
        }
    }
    MemeOrganizerTheme(darkTheme = true) {
        Box(
            Modifier.fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .safeDrawingPadding()
                .observeViewerInteractions(onInteraction),
            content = content,
        )
    }
}

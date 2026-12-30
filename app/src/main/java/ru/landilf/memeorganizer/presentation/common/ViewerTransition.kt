package ru.landilf.memeorganizer.presentation.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier

// Match the default NavHost fade used by settings and search.
private const val TRANSITION_MS = 700

internal val LocalViewerClosing = compositionLocalOf { false }

// VideoView uses a separate surface. Release it before fading out the Compose content.
@Composable
internal fun AnimatedVisibilityScope.ViewerPlaybackScope(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalViewerClosing provides (transition.targetState == EnterExitState.PostExit),
        content = content,
    )
}

@Composable
internal fun <T : Any> ViewerTransition(
    item: T?,
    viewer: @Composable (T) -> Unit,
    grid: @Composable () -> Unit,
) {
    AnimatedContent(
        targetState = item,
        modifier = Modifier.fillMaxSize(),
        contentKey = { it != null },
        transitionSpec = {
            fadeIn(tween(TRANSITION_MS)) togetherWith fadeOut(tween(TRANSITION_MS))
        },
        label = "Media viewer",
    ) { target ->
        if (target == null) grid() else ViewerPlaybackScope { viewer(target) }
    }
}

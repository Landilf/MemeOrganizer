package ru.landilf.memeorganizer.presentation.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics

internal val LocalViewerClosing = compositionLocalOf { false }
internal val LocalViewerMotion = compositionLocalOf<ViewerSwipeMotion> { error("Missing viewer") }

@Composable
internal fun <T : Any> ViewerTransition(
    item: T?,
    viewer: @Composable (T) -> Unit,
    grid: @Composable () -> Unit,
) {
    val visibility = updateTransition(item, label = "Media viewer")
    val shown = item ?: visibility.currentState
    val motion =
        key(shown != null) {
            val scope = rememberCoroutineScope()
            remember { ViewerSwipeMotion(scope) }
        }
    Box(Modifier.fillMaxSize()) {
        // Retain the scroll position and thumbnails throughout the gesture and exit.
        Box(
            Modifier.fillMaxSize()
                .drawWithContent {
                    if (item == null || visibility.currentState == null || motion.displaced) {
                        drawContent()
                    }
                }
                .graphicsLayer()
                .then(if (item != null) Modifier.clearAndSetSemantics {} else Modifier)
        ) {
            grid()
        }
        visibility.AnimatedVisibility(
            visible = { it != null },
            modifier = Modifier.fillMaxSize(),
            enter = fadeIn(tween(700)),
            // The swipe already moved the media off screen. Only ordinary Back needs a fade.
            exit = if (motion.dismissing) ExitTransition.None else fadeOut(tween(VIEWER_SETTLE_MS)),
        ) {
            if (shown != null) {
                val closing = transition.targetState == EnterExitState.PostExit
                CompositionLocalProvider(
                    LocalViewerClosing provides closing,
                    LocalViewerMotion provides motion,
                ) {
                    Box(Modifier.fillMaxSize().pointerInput(Unit) {}) {
                        viewer(shown)
                        if (motion.dismissing) Box(Modifier.fillMaxSize().pointerInput(Unit) {})
                    }
                }
            }
        }
    }
}

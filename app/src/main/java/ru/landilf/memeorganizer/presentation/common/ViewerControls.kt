package ru.landilf.memeorganizer.presentation.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp

private const val FADE_MS = 200

internal val viewerPanelColor: Color
    @Composable get() = MaterialTheme.colorScheme.background.copy(alpha = 0.76f)

@Composable
internal fun Modifier.viewerSystemBars(visible: Boolean): Modifier {
    val insets = WindowInsets.safeDrawing
    val color = viewerPanelColor
    val opacity =
        animateFloatAsState(
            targetValue = if (visible) 1f else 0f,
            animationSpec = tween(FADE_MS),
            label = "Viewer system bars",
        )
    return drawWithContent {
        drawContent()
        // Zoomed and dragged media can draw past the padding. Shade only the outer strips.
        if (opacity.value > 0f) {
            clipRect(
                left = insets.getLeft(this, layoutDirection).toFloat(),
                top = insets.getTop(this).toFloat(),
                right = size.width - insets.getRight(this, layoutDirection),
                bottom = size.height - insets.getBottom(this),
                clipOp = ClipOp.Difference,
            ) {
                drawRect(color, alpha = opacity.value)
            }
        }
    }
}

@Composable
internal fun BoxScope.ViewerOverlay(
    visible: Boolean,
    alignment: Alignment,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = visible && !LocalViewerMotion.current.dismissing,
        modifier = Modifier.align(alignment),
        enter = fadeIn(tween(FADE_MS)),
        exit = fadeOut(tween(FADE_MS)),
    ) {
        content()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BoxScope.ViewerTopBar(
    visible: Boolean,
    onBack: () -> Unit,
    name: String? = null,
    actions: @Composable RowScope.() -> Unit,
) {
    ViewerOverlay(visible, Alignment.TopCenter) {
        TopAppBar(
            colors =
                TopAppBarDefaults.topAppBarColors(
                    containerColor = viewerPanelColor,
                    scrolledContainerColor = viewerPanelColor,
                    navigationIconContentColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    actionIconContentColor = MaterialTheme.colorScheme.primary,
                ),
            windowInsets = WindowInsets(0, 0, 0, 0),
            title = {
                if (name != null) Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            navigationIcon = { BackButton(onBack) },
            actions = actions,
        )
    }
}

@Composable
internal fun BoxScope.ViewerBottomBar(
    visible: Boolean,
    onHeight: (Dp) -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    val density = LocalDensity.current
    ViewerOverlay(visible, Alignment.BottomCenter) {
        BottomAppBar(
            modifier =
                Modifier.onSizeChanged { size -> onHeight(with(density) { size.height.toDp() }) },
            windowInsets = WindowInsets(0, 0, 0, 0),
            contentColor = MaterialTheme.colorScheme.primary,
            containerColor = viewerPanelColor,
            content = content,
        )
    }
}

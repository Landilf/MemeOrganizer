package ru.landilf.memeorganizer.presentation

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import ru.landilf.memeorganizer.presentation.common.DropdownMenuSurface

internal fun Modifier.menuAnchorBounds(onBounds: ((Rect) -> Unit)?): Modifier =
    if (onBounds == null) this else onGloballyPositioned { onBounds(it.boundsInRoot()) }

// Keep the anchor and the menu in the same window coordinate space after rotation.
@Composable
internal fun LibraryMenuOverlay(
    anchor: Rect,
    above: Boolean,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val insets = WindowInsets.safeDrawing
    var visible by remember(above) { mutableStateOf(false) }
    LaunchedEffect(above) {
        withFrameNanos {}
        visible = true
    }
    Box(Modifier.fillMaxSize().pointerInput(onDismiss) { detectTapGestures { onDismiss() } }) {
        Layout(
            content = {
                Box(Modifier.width(280.dp).verticalScroll(rememberScrollState())) {
                    DropdownMenuSurface(menuVisible = visible, content = content)
                }
            },
            modifier = Modifier.fillMaxSize(),
        ) { children, constraints ->
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val left = insets.getLeft(this, layoutDirection)
            val right = width - insets.getRight(this, layoutDirection)
            val top = insets.getTop(this)
            val bottom = height - insets.getBottom(this)
            val menu =
                children
                    .single()
                    .measure(
                        Constraints(
                            maxWidth = (right - left).coerceAtLeast(0),
                            maxHeight = (bottom - top).coerceAtLeast(0),
                        )
                    )
            val offset =
                libraryMenuOffset(
                    anchor,
                    above,
                    IntRect(left, top, right, bottom),
                    IntSize(menu.width, menu.height),
                    layoutDirection,
                )
            layout(width, height) { menu.place(offset) }
        }
    }
}

internal fun libraryMenuOffset(
    anchor: Rect,
    above: Boolean,
    safe: IntRect,
    menu: IntSize,
    direction: LayoutDirection,
): IntOffset {
    val x =
        if (direction == LayoutDirection.Ltr) anchor.right.roundToInt() - menu.width
        else anchor.left.roundToInt()
    val y = if (above) anchor.top.roundToInt() - menu.height else anchor.bottom.roundToInt()
    return IntOffset(
        x.coerceIn(safe.left, maxOf(safe.left, safe.right - menu.width)),
        y.coerceIn(safe.top, maxOf(safe.top, safe.bottom - menu.height)),
    )
}

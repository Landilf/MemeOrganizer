package ru.landilf.memeorganizer.presentation.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

@Composable
fun StaggeredMenuItem(
    order: Int,
    itemCount: Int,
    fromBelow: Boolean = false,
    content: @Composable () -> Unit
) {
    val visible = LocalDropdownMenuVisible.current
    val progress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(
            durationMillis = 180,
            delayMillis = (if (visible) order else itemCount - order - 1) * 55
        ),
        label = "dropdownItemProgress"
    )
    Box(
        modifier = Modifier.fillMaxWidth().graphicsLayer {
            alpha = progress
            translationY = (1f - progress) * (size.height + 8.dp.toPx()) * if (fromBelow) 1f else -1f
        }
    ) {
        content()
    }
}

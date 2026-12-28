package ru.landilf.memeorganizer.presentation.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

const val STAGGERED_ITEM_DURATION_MILLIS = 180
const val STAGGERED_ITEM_DELAY_MILLIS = 55

@Composable
fun StaggeredMenuItem(
    order: Int,
    itemCount: Int,
    fromBelow: Boolean = false,
    content: @Composable () -> Unit,
) {
    val visible = LocalDropdownMenuVisible.current
    val progress by
        animateFloatAsState(
            targetValue = if (visible) 1f else 0f,
            animationSpec =
                tween(
                    durationMillis = STAGGERED_ITEM_DURATION_MILLIS,
                    delayMillis =
                        (if (visible) order else itemCount - order - 1) *
                            STAGGERED_ITEM_DELAY_MILLIS,
                ),
            label = "dropdownItemProgress",
        )
    Box(
        modifier =
            Modifier.fillMaxWidth().graphicsLayer {
                alpha = progress
                val distance = size.height + AppSpacing.element.toPx()
                translationY = (1f - progress) * distance * if (fromBelow) 1f else -1f
            }
    ) {
        content()
    }
}

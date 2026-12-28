package ru.landilf.memeorganizer.presentation.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment

@Composable
fun AnimatedExpander(expanded: Boolean, content: @Composable () -> Unit) {
    val duration = DROPDOWN_MENU_ANIMATION_DURATION_MILLIS
    AnimatedVisibility(
        visible = expanded,
        enter =
            expandVertically(tween(duration), expandFrom = Alignment.Top) +
                fadeIn(tween(duration)) +
                slideInVertically(tween(duration)) { -it / 4 },
        exit =
            shrinkVertically(tween(duration), shrinkTowards = Alignment.Top) +
                fadeOut(tween(duration)) +
                slideOutVertically(tween(duration)) { -it / 4 },
    ) {
        content()
    }
}

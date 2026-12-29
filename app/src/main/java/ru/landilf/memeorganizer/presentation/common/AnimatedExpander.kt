package ru.landilf.memeorganizer.presentation.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal val LocalSectionAnimationsEnabled = compositionLocalOf { true }

@Composable
fun AnimatedExpander(expanded: Boolean, content: @Composable () -> Unit) {
    val duration =
        if (LocalSectionAnimationsEnabled.current) DROPDOWN_MENU_ANIMATION_DURATION_MILLIS else 0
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

// Remove inactive controls immediately while the surrounding layout settles.
@Composable
internal fun AnimatedSection(spacing: Dp = 0.dp, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.animatedSectionSize(),
        verticalArrangement = Arrangement.spacedBy(spacing),
    ) {
        content()
    }
}

@Composable
internal fun AnimatedSelectionBar(content: @Composable () -> Unit) {
    Box(Modifier.animatedSectionSize()) {
        // Scaffold stops supplying the bottom inset as soon as the bar has a layout node.
        Spacer(Modifier.windowInsetsBottomHeight(ScaffoldDefaults.contentWindowInsets))
        content()
    }
}

@Composable
private fun Modifier.animatedSectionSize(): Modifier =
    if (LocalSectionAnimationsEnabled.current)
        fillMaxWidth().animateContentSize(tween(DROPDOWN_MENU_ANIMATION_DURATION_MILLIS))
    else fillMaxWidth()

package ru.landilf.memeorganizer.presentation

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.EnterExitState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable

internal fun NavGraphBuilder.screenDestination(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit,
) {
    composable(route, arguments) { entry ->
        val exiting = transition.targetState == EnterExitState.PostExit
        val layer = rememberGraphicsLayer()
        // NavHost fades the popped destination above the returning one. Keep its last
        // drawing, but leave the child unplaced so hit testing reaches the screen below.
        Layout(
            content = { Box { this@composable.content(entry) } },
            modifier =
                Modifier.drawWithContent {
                    if (!exiting) layer.record { this@drawWithContent.drawContent() }
                    drawLayer(layer)
                },
        ) { children, constraints ->
            val screen = children.single().measure(constraints)
            layout(screen.width, screen.height) { if (!exiting) screen.place(0, 0) }
        }
    }
}

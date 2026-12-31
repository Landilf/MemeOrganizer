package ru.landilf.memeorganizer.presentation.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

const val DROPDOWN_MENU_ANIMATION_DURATION_MILLIS = 300
internal val MenuItemPadding =
    PaddingValues(horizontal = AppSpacing.section, vertical = AppSpacing.element)

val LocalAlternativeDropdownMenus = staticCompositionLocalOf { false }
internal val LocalDropdownMenuVisible = staticCompositionLocalOf { false }

@Composable
fun AnimatedDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset.Zero,
    content: @Composable ColumnScope.() -> Unit,
) {
    var popupExpanded by remember { mutableStateOf(expanded) }
    var menuVisible by remember { mutableStateOf(expanded) }

    LaunchedEffect(expanded) {
        if (expanded) {
            if (!popupExpanded) {
                popupExpanded = true
                withFrameNanos {}
            }
            menuVisible = true
        } else if (popupExpanded) {
            menuVisible = false
            popupExpanded = false
        }
    }

    val alpha by
        animateFloatAsState(
            targetValue = if (menuVisible) 1f else 0f,
            animationSpec = tween(DROPDOWN_MENU_ANIMATION_DURATION_MILLIS),
            label = "dropdownMenuAlpha",
        )
    val scale by
        animateFloatAsState(
            targetValue = if (menuVisible) 1f else 0.92f,
            animationSpec = tween(DROPDOWN_MENU_ANIMATION_DURATION_MILLIS),
            label = "dropdownMenuScale",
        )

    DropdownMenu(
        expanded = popupExpanded,
        onDismissRequest = onDismissRequest,
        offset = offset,
        properties = PopupProperties(focusable = expanded, dismissOnClickOutside = true),
        modifier = modifier.widthIn(min = 240.dp),
        shape = RectangleShape,
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        DropdownMenuSurface(menuVisible, alpha, scale, content)
    }
}

@Composable
internal fun DropdownMenuSurface(
    menuVisible: Boolean,
    alpha: Float = 1f,
    scale: Float = 1f,
    content: @Composable ColumnScope.() -> Unit,
) {
    val useContainer = LocalAlternativeDropdownMenus.current
    Surface(
        modifier =
            Modifier.graphicsLayer {
                this.alpha = if (useContainer) alpha else 1f
                scaleX = if (useContainer) scale else 1f
                scaleY = if (useContainer) scale else 1f
            },
        shape = if (useContainer) MenuDefaults.shape else RectangleShape,
        color = if (useContainer) MenuDefaults.containerColor else Color.Transparent,
        tonalElevation = if (useContainer) MenuDefaults.TonalElevation else 0.dp,
        shadowElevation = if (useContainer) MenuDefaults.ShadowElevation else 0.dp,
    ) {
        CompositionLocalProvider(LocalDropdownMenuVisible provides menuVisible) {
            Column(
                modifier = Modifier.padding(vertical = AppSpacing.element),
                verticalArrangement =
                    Arrangement.spacedBy(if (useContainer) 0.dp else AppSpacing.element),
                content = content,
            )
        }
    }
}

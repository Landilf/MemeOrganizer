package ru.landilf.memeorganizer.presentation.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

@Composable
internal fun FloatingMenuItemSurface(content: @Composable () -> Unit) {
    val modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
    if (LocalAlternativeDropdownMenus.current) {
        Box(modifier) { content() }
        return
    }
    Surface(
        modifier = modifier.padding(horizontal = 4.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        shadowElevation = 4.dp,
        content = content,
    )
}

@Composable
internal fun ActionMenuItem(
    order: Int,
    itemCount: Int,
    title: String,
    icon: ImageVector,
    fromBelow: Boolean = true,
    onClick: () -> Unit,
) {
    val alternative = LocalAlternativeDropdownMenus.current
    val menuIcon: @Composable () -> Unit = { Icon(icon, contentDescription = null) }
    StaggeredMenuItem(
        order = if (fromBelow) itemCount - order - 1 else order,
        itemCount = itemCount,
        fromBelow = fromBelow,
    ) {
        FloatingMenuItemSurface {
            DropdownMenuItem(
                text = { Text(title, style = MaterialTheme.typography.titleSmall) },
                leadingIcon = if (alternative) null else menuIcon,
                trailingIcon = if (alternative) menuIcon else null,
                onClick = onClick,
                contentPadding = MenuItemPadding,
            )
        }
    }
}

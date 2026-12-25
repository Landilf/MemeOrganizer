package ru.landilf.memeorganizer.presentation.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun FloatingMenuItemSurface(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    if (LocalAlternativeDropdownMenus.current) {
        Box(modifier.fillMaxWidth()) { content() }
        return
    }
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        shadowElevation = 4.dp,
        content = content,
    )
}

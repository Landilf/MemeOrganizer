package ru.landilf.memeorganizer.presentation.importing

import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.presentation.common.AnimatedDropdownMenu
import ru.landilf.memeorganizer.presentation.common.FloatingMenuItemSurface
import ru.landilf.memeorganizer.presentation.common.LocalAlternativeDropdownMenus
import ru.landilf.memeorganizer.presentation.common.StaggeredMenuItem

@Composable
fun ImportSourceMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onGallery: () -> Unit,
    onFiles: () -> Unit,
) {
    AnimatedDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(min = 240.dp),
        showContainer = false,
    ) {
        StaggeredMenuItem(order = 1, itemCount = 2, fromBelow = true) {
            ImportSourceItem(
                title = R.string.library_import_gallery,
                description = R.string.library_import_gallery_description,
                icon = Icons.Default.PhotoLibrary,
                onClick = onGallery,
            )
        }
        if (!LocalAlternativeDropdownMenus.current) Spacer(Modifier.height(8.dp))
        StaggeredMenuItem(order = 0, itemCount = 2, fromBelow = true) {
            ImportSourceItem(
                title = R.string.library_import_files,
                description = R.string.library_import_files_description,
                icon = Icons.Default.FolderOpen,
                onClick = onFiles,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ImportSourceItem(
    @StringRes title: Int,
    @StringRes description: Int,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    val alternative = LocalAlternativeDropdownMenus.current
    val menuIcon: @Composable () -> Unit = {
        if (alternative) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
        } else {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
                }
            }
        }
    }
    FloatingMenuItemSurface {
        DropdownMenuItem(
            text = {
                Column {
                    Text(
                        text = stringResource(title),
                        modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        softWrap = false,
                    )
                    Text(
                        text = stringResource(description),
                        modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            },
            leadingIcon = if (alternative) null else menuIcon,
            trailingIcon = if (alternative) menuIcon else null,
            onClick = onClick,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

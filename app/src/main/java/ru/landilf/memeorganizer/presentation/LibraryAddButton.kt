package ru.landilf.memeorganizer.presentation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.presentation.common.DROPDOWN_MENU_ANIMATION_DURATION_MILLIS
import ru.landilf.memeorganizer.presentation.importing.ImportSourceMenu

@Composable
internal fun LibraryAddButton(
    tab: MainTab,
    selecting: Boolean,
    menuExpanded: Boolean,
    onMenuChange: (Boolean) -> Unit,
    onCreate: () -> Unit,
    onGallery: () -> Unit,
    onFiles: () -> Unit,
) {
    if (selecting) return
    val scope = rememberCoroutineScope()
    if (tab == MainTab.Albums) {
        FloatingActionButton(onClick = onCreate) {
            Icon(Icons.Default.CreateNewFolder, stringResource(R.string.albums_create))
        }
    } else if (tab == MainTab.Home) {
        val addIconRotation by
            animateFloatAsState(
                targetValue = if (menuExpanded) 45f else 0f,
                animationSpec = tween(DROPDOWN_MENU_ANIMATION_DURATION_MILLIS),
                label = "importMenuIconRotation",
            )
        fun dismissThen(action: () -> Unit) {
            onMenuChange(false)
            scope.launch {
                delay(DROPDOWN_MENU_ANIMATION_DURATION_MILLIS.toLong())
                action()
            }
        }
        Box {
            FloatingActionButton(onClick = { onMenuChange(!menuExpanded) }) {
                Icon(
                    Icons.Default.Add,
                    stringResource(
                        if (menuExpanded) R.string.library_import_close_menu
                        else R.string.library_add
                    ),
                    modifier = Modifier.graphicsLayer { rotationZ = addIconRotation },
                )
            }
            ImportSourceMenu(
                expanded = menuExpanded,
                onDismiss = { onMenuChange(false) },
                onGallery = { dismissThen(onGallery) },
                onFiles = { dismissThen(onFiles) },
            )
        }
    }
}

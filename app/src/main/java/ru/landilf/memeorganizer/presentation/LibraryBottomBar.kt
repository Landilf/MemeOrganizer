package ru.landilf.memeorganizer.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.album.Album
import ru.landilf.memeorganizer.presentation.common.SelectionAction

internal enum class MainTab(val title: Int, val icon: ImageVector, val message: Int) {
    Albums(R.string.navigation_albums, Icons.Default.Collections, R.string.albums_empty),
    Home(R.string.navigation_home, Icons.Default.Home, R.string.library_empty),
    Favorites(R.string.navigation_favorites, Icons.Default.Favorite, R.string.favorites_empty),
}

@Composable
internal fun LibraryBottomBar(
    currentPage: Int,
    onPageSelected: (Int) -> Unit,
    albumWithOptions: Album?,
    onRename: (Album) -> Unit,
    onDeleteAlbum: (Album) -> Unit,
    hasSelection: Boolean,
    hasAlbums: Boolean,
    onSelectAll: () -> Unit,
    onAddToAlbum: () -> Unit,
    onDeleteSelection: () -> Unit,
) {
    if (albumWithOptions != null)
        NavigationBar {
            SelectionAction(
                stringResource(R.string.albums_rename),
                Icons.Default.Edit,
                onClick = { onRename(albumWithOptions) },
            )
            SelectionAction(
                stringResource(R.string.albums_delete),
                Icons.Default.Delete,
                onClick = { onDeleteAlbum(albumWithOptions) },
            )
        }
    else if (hasSelection)
        NavigationBar {
            SelectionAction(
                stringResource(R.string.import_select_all),
                Icons.Default.SelectAll,
                onClick = onSelectAll,
            )
            SelectionAction(
                stringResource(R.string.albums_add_memes),
                Icons.Default.Collections,
                onClick = onAddToAlbum,
                enabled = hasAlbums,
            )
            SelectionAction(
                stringResource(R.string.import_delete),
                Icons.Default.Delete,
                onClick = onDeleteSelection,
            )
        }
    else
        NavigationBar {
            MainTab.entries.forEachIndexed { index, tab ->
                NavigationBarItem(
                    selected = currentPage == index,
                    onClick = { onPageSelected(index) },
                    icon = { Icon(tab.icon, contentDescription = null) },
                    label = { Text(stringResource(tab.title)) },
                    colors =
                        NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primary,
                            unselectedIconColor = MaterialTheme.colorScheme.primary,
                            unselectedTextColor = MaterialTheme.colorScheme.primary,
                        ),
                )
            }
        }
}

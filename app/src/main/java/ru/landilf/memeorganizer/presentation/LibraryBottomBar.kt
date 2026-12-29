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
    albumCount: Int,
    deletableAlbumIds: Set<Long>,
    albumWithOptions: Album?,
    onRename: (Album) -> Unit,
    onDeleteAlbum: (Set<Long>) -> Unit,
    hasSelection: Boolean,
    onSelectAll: () -> Unit,
    onAddToAlbum: () -> Unit,
    onDeleteSelection: () -> Unit,
) {
    if (albumCount > 0)
        NavigationBar {
            SelectionAction(
                stringResource(R.string.albums_rename),
                Icons.Default.Edit,
                onClick = { albumWithOptions?.let(onRename) },
                enabled = albumWithOptions != null,
            )
            SelectionAction(
                stringResource(
                    if (albumCount > 1) R.string.albums_delete_many else R.string.albums_delete
                ),
                Icons.Default.Delete,
                onClick = { onDeleteAlbum(deletableAlbumIds) },
                enabled = deletableAlbumIds.size == albumCount,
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
                LibraryTab(tab.title, tab.icon, currentPage == index) { onPageSelected(index) }
            }
        }
}

@Composable
internal fun RowScope.LibraryTab(
    title: Int,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    NavigationBarItem(
        selected = selected,
        onClick = onClick,
        icon = { Icon(icon, contentDescription = null) },
        label = { Text(stringResource(title)) },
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

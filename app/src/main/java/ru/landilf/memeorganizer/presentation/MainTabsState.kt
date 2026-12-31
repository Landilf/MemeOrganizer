package ru.landilf.memeorganizer.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable

internal enum class LibraryMenu {
    Import,
    Sort,
}

internal data class MainTabsState(
    val albumId: Long? = null,
    val systemAlbum: SystemAlbum? = null,
    val memeId: Long? = null,
    val viewerTab: MainTab = MainTab.Home,
) : java.io.Serializable {
    fun openAlbum(id: Long) = MainTabsState(albumId = id)

    fun openSystemAlbum(album: SystemAlbum) = MainTabsState(systemAlbum = album)

    fun openViewer(id: Long, tab: MainTab) = copy(memeId = id, viewerTab = tab)

    fun closeViewer() = copy(memeId = null)
}

@Composable
internal fun rememberLibraryMenu(
    tab: MainTab,
    selecting: Boolean,
    state: MainTabsState,
): MutableState<LibraryMenu?> {
    val menu = rememberSaveable { mutableStateOf<LibraryMenu?>(null) }
    LaunchedEffect(tab, selecting, state) {
        if (
            selecting ||
                state.memeId != null ||
                state.albumId != null ||
                state.systemAlbum != null ||
                tab == MainTab.Albums ||
                (tab != MainTab.Home && menu.value == LibraryMenu.Import)
        ) {
            menu.value = null
        }
    }
    return menu
}

internal sealed interface AlbumAction : java.io.Serializable {
    data object Create : AlbumAction

    data class Edit(val id: Long, val name: String) : AlbumAction

    data class Delete(val ids: Set<Long>) : AlbumAction
}

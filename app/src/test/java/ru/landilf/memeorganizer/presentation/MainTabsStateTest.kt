package ru.landilf.memeorganizer.presentation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MainTabsStateTest {
    @Test
    fun closingViewerKeepsAlbumContext() {
        val state = MainTabsState().openAlbum(17).openViewer(9, MainTab.Albums)
        assertEquals(MainTab.Albums, state.viewerTab)
        val closed = state.closeViewer()
        assertNull(closed.memeId)
        assertEquals(17L, closed.albumId)
    }

    @Test
    fun switchingAlbumClearsPriorSource() {
        val recent = MainTabsState().openAlbum(17).openSystemAlbum(SystemAlbum.RecentlyUsed)
        assertNull(recent.albumId)
        assertEquals(SystemAlbum.RecentlyUsed, recent.systemAlbum)
        assertNull(recent.openAlbum(42).systemAlbum)
    }
}

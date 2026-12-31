package ru.landilf.memeorganizer.presentation

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.*
import org.junit.Test

class MemeSelectionTest {
    @Test
    fun viewerChangesStayInTheirGridAndRemovedItemsLeaveSelection() {
        val album = MemeSelection()
        val home = MemeSelection()
        album.toggle(1)
        album.hold(1) { album.toggle(2) }
        assertEquals(setOf(1L, 2L), album.ids)
        assertTrue(home.ids.isEmpty())
        album.retainVisible(setOf(2L, 3L))
        assertEquals(setOf(2L), album.ids)
        album.retainVisible(emptySet())
        var opened = false
        album.tap(3) { opened = true }
        assertTrue(opened)
    }

    @Test
    fun holdStartsSelectionThenPreviewsWithoutChangingIt() {
        val selection = MemeSelection()
        val opened = mutableListOf<Long>()
        selection.tap(1) { opened.add(1) }
        selection.hold(1) { fail() }
        selection.tap(2) { fail() }
        selection.hold(1) { opened.add(1) }
        selection.hold(3) { opened.add(3) }
        assertEquals(setOf(1L, 2L), selection.ids)
        selection.tap(1) { fail() }
        selection.tap(2) { fail() }
        selection.tap(4) { opened.add(4) }
        assertEquals(listOf(1L, 1L, 3L, 4L), opened)
    }

    @Test
    fun repeatedSelectionAndCheckboxRemovalAreIdempotent() {
        val selection = MemeSelection()
        selection.select(1)
        selection.select(1)
        selection.toggle(2)
        selection.deselect(1)
        selection.deselect(1)
        assertEquals(setOf(2L), selection.ids)
        selection.toggle(2)
        assertTrue(selection.ids.isEmpty())
    }

    @Test
    fun replacingSelectionAndRestoringKeepsOrderAndIndependentSnapshots() {
        val selection = MemeSelection(setOf(8L))
        selection.replace(linkedSetOf(5L, 3L, Long.MAX_VALUE))
        val saved = with(MemeSelection.saver) { SaverScope { true }.save(selection) }
        val restored = requireNotNull(MemeSelection.saver.restore(requireNotNull(saved)))
        selection.clear()
        assertEquals(listOf(5L, 3L, Long.MAX_VALUE), restored.ids.toList())
        assertTrue(selection.ids.isEmpty())
    }
}

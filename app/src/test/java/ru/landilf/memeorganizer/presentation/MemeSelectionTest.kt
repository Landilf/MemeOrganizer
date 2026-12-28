package ru.landilf.memeorganizer.presentation

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.*
import org.junit.Test

class MemeSelectionTest {
    @Test
    fun repeatedLongPressAndCheckboxRemovalAreIdempotent() {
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

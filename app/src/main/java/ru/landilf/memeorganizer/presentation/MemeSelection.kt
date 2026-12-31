package ru.landilf.memeorganizer.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

internal class MemeSelection(initial: Set<Long> = emptySet()) {
    var ids by mutableStateOf(initial)
        private set

    fun retainVisible(visible: Set<Long>) {
        ids = ids.intersect(visible)
    }

    fun tap(id: Long, open: () -> Unit) {
        if (ids.isEmpty()) open() else toggle(id)
    }

    fun hold(id: Long, open: () -> Unit) {
        if (ids.isEmpty()) select(id) else open()
    }

    fun select(id: Long) {
        ids = ids + id
    }

    fun deselect(id: Long) {
        ids = ids - id
    }

    fun toggle(id: Long) {
        if (id in ids) deselect(id) else select(id)
    }

    fun replace(selection: Set<Long>) {
        ids = selection
    }

    fun clear() {
        ids = emptySet()
    }

    companion object {
        val saver =
            Saver<MemeSelection, LongArray>(
                save = { it.ids.toLongArray() },
                restore = { MemeSelection(it.toSet()) },
            )
    }
}

@Composable
internal fun rememberMemeSelection(resetVersion: Int = 0) =
    rememberSaveable(resetVersion, saver = MemeSelection.saver) { MemeSelection() }

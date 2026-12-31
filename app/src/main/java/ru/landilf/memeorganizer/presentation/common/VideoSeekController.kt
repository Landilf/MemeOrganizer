package ru.landilf.memeorganizer.presentation.common

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal class VideoSeekController {
    var duration by mutableIntStateOf(0)
        private set

    var available by mutableStateOf(true)
        private set

    private var position by mutableIntStateOf(0)
    private var dragPosition by mutableStateOf<Int?>(null)
    val displayedPosition
        get() = dragPosition ?: position

    val scrubbing
        get() = dragPosition != null

    private var inFlight = false
    private var queued: Int? = null
    private var send: ((Int) -> Unit)? = null

    fun prepare(durationMillis: Int, seek: (Int) -> Unit) {
        reset()
        duration = durationMillis.coerceAtLeast(0)
        send = seek
    }

    fun reset() {
        send = null
        duration = 0
        position = 0
        dragPosition = null
        inFlight = false
        queued = null
        available = true
    }

    fun refresh(currentPosition: () -> Int) {
        if (!scrubbing && !inFlight) position = currentPosition()
    }

    fun scrub(fraction: Float) {
        dragPosition = (fraction * duration).toInt()
    }

    fun finishScrub() {
        val target = dragPosition ?: return
        dragPosition = null
        request(target)
    }

    fun skip(forward: Boolean, currentPosition: () -> Int) {
        val from = if (inFlight || scrubbing) displayedPosition else currentPosition()
        request(from + if (forward) STEP_MS else -STEP_MS)
    }

    private fun request(target: Int) {
        val seek = send ?: return
        if (!available) return
        position = target.coerceIn(0, duration)
        if (inFlight) {
            queued = position
            return
        }
        inFlight = true
        try {
            seek(position)
        } catch (_: IllegalStateException) {
            inFlight = false
            available = false
        }
    }

    fun complete() {
        inFlight = false
        val next = queued
        queued = null
        if (next != null) request(next)
    }

    private companion object {
        const val STEP_MS = 5000
    }
}

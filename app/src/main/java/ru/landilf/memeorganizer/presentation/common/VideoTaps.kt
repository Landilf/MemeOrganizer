package ru.landilf.memeorganizer.presentation.common

internal class VideoTaps(private val minGapMillis: Long, private val timeoutMillis: Long) {
    private var firstUp: Long? = null
    private var firstForward = false

    fun isDoubleTap(down: Long, up: Long, forward: Boolean): Boolean {
        val previous = firstUp
        // A missed tap must not pair with the next tap on the opposite side.
        if (previous != null && firstForward == forward) {
            val gap = down - previous
            if (gap < minGapMillis) return false
            if (gap <= timeoutMillis) {
                cancel()
                return true
            }
        }
        firstUp = up
        firstForward = forward
        return false
    }

    fun cancel() {
        firstUp = null
    }
}

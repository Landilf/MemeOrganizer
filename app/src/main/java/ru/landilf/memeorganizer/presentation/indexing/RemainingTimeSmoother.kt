package ru.landilf.memeorganizer.presentation.indexing

import kotlin.math.exp

/** Smooths the predicted finish time so that elapsed time still counts down normally. */
internal class RemainingTimeSmoother {
    private var finishAt: Double? = null
    private var updatedAt: Long? = null

    fun reset() {
        finishAt = null
        updatedAt = null
    }

    fun update(now: Long, remaining: Long?): Long? {
        if (remaining == null) {
            reset()
            return null
        }
        if (remaining <= 0) {
            reset()
            return 0
        }
        val target = now.toDouble() + remaining
        val previous = finishAt
        val lastUpdate = updatedAt
        val smoothed =
            if (previous == null || lastUpdate == null || now < lastUpdate) target
            else {
                val weight = 1.0 - exp(-(now - lastUpdate).toDouble() / SMOOTHING_MILLIS)
                previous + (target - previous) * weight
            }
        finishAt = smoothed
        updatedAt = now
        return (smoothed - now).toLong().coerceAtLeast(1)
    }

    private companion object {
        const val SMOOTHING_MILLIS = 10_000.0
    }
}

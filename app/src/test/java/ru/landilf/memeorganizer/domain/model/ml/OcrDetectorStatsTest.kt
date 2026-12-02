package ru.landilf.memeorganizer.domain.model.ml

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OcrDetectorStatsTest {
    @Test
    fun `aggregates confidence and boxes over frames`() {
        val stats = OcrDetectorStats()
        listOf(Float.NaN, -1f, 0.2f, 0.4f, 0.8f, 2f).forEach { stats.recordScore(it, 0.4f) }
        stats.recordBoxes(2, listOf(0.8f))
        stats.recordScore(0.6f, 0.4f)
        stats.recordBoxes(1, listOf(0.6f))
        assertEquals(0.8f, stats.maxRawScore!!, 0f)
        assertEquals(3L, stats.aboveThreshold)
        assertEquals(3L, stats.validBoxes)
        assertEquals(2L, stats.afterNms)
        assertEquals(0.8f, stats.maxAfterNms!!, 0f)
    }

    @Test
    fun `no valid detections retains null maxima`() {
        val stats = OcrDetectorStats()
        stats.recordScore(Float.POSITIVE_INFINITY, 0.4f)
        stats.recordBoxes(0, emptyList())
        assertNull(stats.maxRawScore)
        assertNull(stats.maxAfterNms)
        assertEquals(0L, stats.afterNms)
    }
}

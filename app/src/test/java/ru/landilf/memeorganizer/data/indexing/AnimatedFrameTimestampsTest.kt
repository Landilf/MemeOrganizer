package ru.landilf.memeorganizer.data.indexing

import org.junit.Assert.assertEquals
import org.junit.Test

class AnimatedFrameTimestampsTest {
    @Test
    fun samplesEntireDurationWithoutGoingPastEnd() {
        assertEquals(listOf(0L), animatedFrameTimestamps(500).toList())
        assertEquals(listOf(0L, 500L, 1_000L, 1_500L), animatedFrameTimestamps(2_000).toList())
        assertEquals(listOf(0L, 500L, 1_000L), animatedFrameTimestamps(1_100).toList())
    }

    @Test
    fun samplesVideoOncePerSecond() {
        assertEquals(listOf(0L), videoFrameTimestamps(1_000, 4).toList())
        assertEquals(listOf(0L, 1_000L), videoFrameTimestamps(2_000, 4).toList())
        assertEquals(listOf(0L, 1_000L, 2_000L), videoFrameTimestamps(2_100, 4).toList())
    }

    @Test
    fun samplesVideoAtSelectedFractionalRate() {
        assertEquals(listOf(0L, 4_000L), videoFrameTimestamps(8_000, 1).toList())
        assertEquals(listOf(0L, 1_333L, 2_666L, 4_000L), videoFrameTimestamps(5_000, 3).toList())
        assertEquals(listOf(0L, 400L, 800L), videoFrameTimestamps(1_000, 10).toList())
    }
}

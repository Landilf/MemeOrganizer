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
}

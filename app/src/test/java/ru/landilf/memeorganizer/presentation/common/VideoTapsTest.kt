package ru.landilf.memeorganizer.presentation.common

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoTapsTest {
    private val taps = VideoTaps(minGapMillis = 40, timeoutMillis = 300)

    @Test
    fun secondPressAtDeadlineCountsEvenIfReleasedLater() {
        assertFalse(taps.isDoubleTap(0, 80, forward = true))
        assertTrue(taps.isDoubleTap(380, 460, forward = true))
    }

    @Test
    fun lateTapStartsAnotherPair() {
        assertFalse(taps.isDoubleTap(0, 120, forward = true))
        assertFalse(taps.isDoubleTap(421, 501, forward = true))
        assertTrue(taps.isDoubleTap(550, 630, forward = true))
    }

    @Test
    fun minimumGapStartsAtRelease() {
        assertFalse(taps.isDoubleTap(0, 120, forward = true))
        assertFalse(taps.isDoubleTap(159, 180, forward = true))
    }

    @Test
    fun swipeBreaksThePair() {
        assertFalse(taps.isDoubleTap(0, 80, forward = true))
        taps.cancel()
        assertFalse(taps.isDoubleTap(210, 290, forward = true))
    }

    @Test
    fun consecutivePairsSeekOnceEach() {
        assertFalse(taps.isDoubleTap(0, 80, forward = true))
        assertTrue(taps.isDoubleTap(120, 200, forward = true))
        assertFalse(taps.isDoubleTap(260, 340, forward = true))
        assertTrue(taps.isDoubleTap(410, 490, forward = true))
    }

    @Test
    fun alternatingPairsKeepTheFullGapAfterRelease() {
        for ((down, forward) in listOf(0L to true, 480L to false, 1040L to true, 1520L to false)) {
            assertFalse(taps.isDoubleTap(down, down + 90, forward))
            val second = down + if (forward) 235 else 320
            assertTrue(taps.isDoubleTap(second, second + 90, forward))
        }
    }

    @Test
    fun missedTapDoesNotStealFirstPressInOppositeDirection() {
        assertFalse(taps.isDoubleTap(0, 80, forward = true))
        assertFalse(taps.isDoubleTap(210, 290, forward = false))
        assertTrue(taps.isDoubleTap(420, 500, forward = false))
    }
}

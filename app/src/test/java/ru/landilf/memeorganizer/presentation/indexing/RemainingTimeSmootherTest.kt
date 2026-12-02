package ru.landilf.memeorganizer.presentation.indexing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemainingTimeSmootherTest {
    @Test
    fun countsDownAndGraduallyAdjustsFinishTime() {
        val smoother = RemainingTimeSmoother()
        assertEquals(20_000L, smoother.update(1_000, 20_000))
        assertEquals(19_000L, smoother.update(2_000, 19_000))
        val adjusted = requireNotNull(smoother.update(3_000, 40_000))
        assertTrue(adjusted > 18_000 && adjusted < 40_000)
    }

    @Test
    fun clearsOldPredictionWhenUnavailableOrReset() {
        val smoother = RemainingTimeSmoother()
        smoother.update(1_000, 20_000)
        assertNull(smoother.update(2_000, null))
        assertEquals(5_000L, smoother.update(3_000, 5_000))
        smoother.reset()
        assertEquals(0L, smoother.update(4_000, 0))
        assertEquals(8_000L, smoother.update(5_000, 8_000))
    }
}

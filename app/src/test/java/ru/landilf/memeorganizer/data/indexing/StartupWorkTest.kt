package ru.landilf.memeorganizer.data.indexing

import org.junit.Assert.assertEquals
import org.junit.Test

class StartupWorkTest {
    @Test
    fun restoreMissingAndSupersededWork() {
        assertEquals(StartupWork.ScheduleMissing, startupWork(false, false, false, 0, 0))
        assertEquals(StartupWork.Replace, startupWork(true, true, true, 0, 0))
    }

    @Test
    fun repeatedRestartsDoNotReplaceLiveWorkOrBypassRealFailureBackoff() {
        for (attempt in 1..6) {
            assertEquals(StartupWork.Keep, startupWork(true, false, false, attempt, 0))
            assertEquals(StartupWork.Replace, startupWork(true, false, true, attempt, 0))
        }
        assertEquals(StartupWork.Keep, startupWork(true, false, true, 0, 0))
        assertEquals(StartupWork.Keep, startupWork(true, false, true, 2, 2))
    }
}

package ru.landilf.memeorganizer.data.ml

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelDownloadRangeTest {
    @Test
    fun acceptsRangeStartingAtSavedOffsetForExpectedArchive() {
        assertTrue(isValidModelDownloadRange("bytes 100-999/1000", 100, 1000))
    }

    @Test
    fun rejectsDifferentOffsetsSizesAndMalformedRanges() {
        assertFalse(isValidModelDownloadRange("bytes 99-999/1000", 100, 1000))
        assertFalse(isValidModelDownloadRange("bytes 100-999/2000", 100, 1000))
        assertFalse(isValidModelDownloadRange("bytes 100-1000/1000", 100, 1000))
        assertFalse(isValidModelDownloadRange("bytes 100-99/1000", 100, 1000))
        assertFalse(isValidModelDownloadRange("bytes 100-999/*", 100, 1000))
    }
}

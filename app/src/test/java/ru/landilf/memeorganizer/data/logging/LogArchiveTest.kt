package ru.landilf.memeorganizer.data.logging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LogArchiveTest {
    @Test
    fun exportsKeepTheirFormatAndUseFreshNames() {
        val full = LogArchive(includeMedia = true)
        val events = LogArchive(includeMedia = false)
        assertEquals("application/zip", full.mime)
        assertEquals("application/gzip", events.mime)
        assertTrue(
            full.name.matches(Regex("meme-organizer-full-debug-\\d{8}-\\d{6}-[a-f0-9]{8}\\.zip"))
        )
        assertTrue(
            events.name.matches(
                Regex("meme-organizer-events-\\d{8}-\\d{6}-[a-f0-9]{8}\\.jsonl\\.gz")
            )
        )
        assertNotEquals(full.name, LogArchive(true).name)
        assertNotEquals(events.name, LogArchive(false).name)
    }
}

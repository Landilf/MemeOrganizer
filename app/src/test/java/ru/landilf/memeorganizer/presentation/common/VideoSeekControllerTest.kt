package ru.landilf.memeorganizer.presentation.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class VideoSeekControllerTest {
    private val sent = mutableListOf<Int>()
    private val seek = VideoSeekController().apply { prepare(24000) { sent.add(it) } }

    @Test
    fun consecutiveSkipsAccumulateFromLatestTarget() {
        seek.skip(true) { 8000 }
        seek.skip(true) { error("stale player position") }
        seek.skip(false) { error("stale player position") }
        seek.skip(false) { error("stale player position") }
        assertEquals(listOf(13000), sent)
        seek.complete()
        assertEquals(listOf(13000, 8000), sent)
        seek.refresh { error("still seeking") }
        seek.complete()
        seek.refresh { 8123 }
        assertEquals(8123, seek.displayedPosition)
    }

    @Test
    fun completionCannotOverwriteNewDrag() {
        seek.skip(true) { 3000 }
        seek.skip(false) { 0 }
        seek.scrub(.75f)
        seek.complete()
        assertEquals(18000, seek.displayedPosition)
        seek.finishScrub()
        seek.complete()
        assertEquals(listOf(8000, 3000, 18000), sent)
    }

    @Test
    fun boundariesClampAndResetDropsQueuedTarget() {
        seek.skip(false) { 1200 }
        seek.skip(true) { 0 }
        seek.reset()
        seek.prepare(10000) { sent.add(it) }
        seek.complete()
        seek.skip(true) { 9000 }
        assertEquals(listOf(0, 10000), sent)
    }

    @Test
    fun playerFailureDisablesSeekingUntilPrepared() {
        seek.prepare(20000) { throw IllegalStateException() }
        seek.skip(true) { 0 }
        assertFalse(seek.available)
        seek.prepare(20000) { sent.add(it) }
        seek.skip(true) { 0 }
        assertEquals(listOf(5000), sent)
    }
}

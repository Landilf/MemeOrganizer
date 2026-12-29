package ru.landilf.memeorganizer.presentation.common

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class PickerThumbnailsTest {
    @Test
    fun sizeAccountsForPaddingAndGapsAndCapsLargeWindows() {
        assertEquals(0, pickerThumbnailSize(0, 8))
        assertEquals(320, pickerThumbnailSize(992, 8))
        assertEquals(352, pickerThumbnailSize(993, 8))
        assertEquals(352, pickerThumbnailSize(1080, 8))
        assertEquals(512, pickerThumbnailSize(2400, 8))
    }

    @Test
    fun albumCoversUseTwoColumnsAndThreeGaps() {
        assertEquals(480, pickerThumbnailSize(996, 12, columns = 2))
        assertEquals(512, pickerThumbnailSize(997, 12, columns = 2))
        assertEquals(0, pickerThumbnailSize(36, 12, columns = 2))
    }

    @Test
    fun systemThumbnailAvoidsDecodingOriginalUnlessUnavailable() = runTest {
        assertEquals("system", loadPickerPreview({ "system" }) { error("Unexpected decode") })
        assertEquals("original", loadPickerPreview({ null }) { "original" })
        assertEquals("original", loadPickerPreview({ throw IOException() }) { "original" })
    }

    @Test
    fun cancellationNeverStartsFallback() = runTest {
        try {
            loadPickerPreview<String>({ throw CancellationException() }) {
                error("Unexpected decode")
            }
            fail("Expected cancellation")
        } catch (_: CancellationException) {
            // Expected.
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun visibleRequestCanStartWhileBackgroundRequestsQueue() = runTest {
        val slots = ThumbnailSlots()
        val release = CompletableDeferred<Unit>()
        val order = mutableListOf<String>()
        repeat(3) { index ->
            launch {
                slots.decode(prefetch = true) {
                    order.add("background $index")
                    release.await()
                }
            }
        }
        runCurrent()
        launch { slots.decode { order.add("visible") } }
        runCurrent()
        assertEquals(listOf("background 0", "visible"), order)
        release.complete(Unit)
        runCurrent()
        assertEquals(4, order.size)
    }
}

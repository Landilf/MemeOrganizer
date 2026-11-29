package ru.landilf.memeorganizer.data.ml

import org.junit.Assert.assertEquals
import org.junit.Test

class YoloTextBoxTest {
    @Test
    fun nmsKeepsBestOverlappingBoxAndSeparateBox() {
        val best = YoloTextBox(0f, 0f, 10f, 10f, 0.9f)
        val duplicate = YoloTextBox(1f, 1f, 11f, 11f, 0.8f)
        val separate = YoloTextBox(20f, 20f, 30f, 30f, 0.7f)
        assertEquals(listOf(best, separate), suppressOverlappingTextBoxes(listOf(duplicate, separate, best), 0.45f))
    }
}

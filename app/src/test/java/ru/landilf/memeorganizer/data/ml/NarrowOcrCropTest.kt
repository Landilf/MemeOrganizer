package ru.landilf.memeorganizer.data.ml

import org.junit.Assert.assertEquals
import org.junit.Test

class NarrowOcrCropTest {
    @Test
    fun `expands tall box around its center`() {
        val result = expandNarrowOcrBox(YoloTextBox(40f, 10f, 50f, 40f, 0.9f), 100, 400)
        assertEquals(30f, result.left, 0f)
        assertEquals(60f, result.right, 0f)
        assertEquals(10f, result.top, 0f)
        assertEquals(40f, result.bottom, 0f)
    }

    @Test
    fun `keeps crop inside image edges`() {
        val left = expandNarrowOcrBox(YoloTextBox(1f, 0f, 5f, 20f, 1f), 100, 200)
        val right = expandNarrowOcrBox(YoloTextBox(95f, 0f, 99f, 20f, 1f), 100, 200)
        assertEquals(0f, left.left, 0f)
        assertEquals(20f, left.right, 0f)
        assertEquals(80f, right.left, 0f)
        assertEquals(100f, right.right, 0f)
    }

    @Test
    fun `preserves ordinary box and caps expansion at image width`() {
        val ordinary = YoloTextBox(10f, 0f, 30f, 20f, 1f)
        assertEquals(ordinary, expandNarrowOcrBox(ordinary, 100, 400))
        val wide = expandNarrowOcrBox(YoloTextBox(2f, 0f, 4f, 40f, 1f), 10, 400)
        assertEquals(0f, wide.left, 0f)
        assertEquals(10f, wide.right, 0f)
    }

    @Test
    fun `only expands boxes up to ten percent of image height`() {
        val atLimit = YoloTextBox(40f, 0f, 45f, 20f, 1f)
        val overLimit = YoloTextBox(40f, 0f, 45f, 21f, 1f)
        assertEquals(
            20f,
            expandNarrowOcrBox(atLimit, 100, 200).right -
                expandNarrowOcrBox(atLimit, 100, 200).left,
            0f,
        )
        assertEquals(overLimit, expandNarrowOcrBox(overLimit, 100, 200))
    }
}

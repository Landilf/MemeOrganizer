package ru.landilf.memeorganizer.data.ml

import org.junit.Assert.assertEquals
import org.junit.Test

class YoloTextBoxTest {
    @Test
    fun mapsStretchedDetectorCoordinatesAndRejectsTinyBoxes() {
        val box = mapYoloBox(320f, 160f, 64f, 64f, 0.8f, 1280, 640, 640)!!
        assertEquals(576f, box.left, 0f)
        assertEquals(704f, box.right, 0f)
        assertEquals(128f, box.top, 0f)
        assertEquals(192f, box.bottom, 0f)
        assertEquals(null, mapYoloBox(1f, 10f, 3f, 10f, 0.8f, 640, 640, 640))
    }

    @Test
    fun clusteringMergesNearbyWordsButKeepsDistantWordsAndRowsSeparate() {
        val boxes =
            listOf(
                YoloTextBox(0f, 0f, 10f, 10f, 0.8f),
                YoloTextBox(15f, 1f, 25f, 11f, 0.9f),
                YoloTextBox(60f, 0f, 70f, 10f, 0.7f),
                YoloTextBox(0f, 25f, 10f, 35f, 0.6f),
            )
        assertEquals(
            listOf(YoloTextBox(0f, 0f, 25f, 11f, 0.9f), boxes[2], boxes[3]),
            clusterTextLines(boxes, LineClustering(0.6f, 2f)),
        )
        assertEquals(
            emptyList<YoloTextBox>(),
            clusterTextLines(emptyList(), LineClustering(0.6f, 2f)),
        )
    }

    @Test
    fun nmsKeepsBestOverlappingBoxAndSeparateBox() {
        val best = YoloTextBox(0f, 0f, 10f, 10f, 0.9f)
        val duplicate = YoloTextBox(1f, 1f, 11f, 11f, 0.8f)
        val separate = YoloTextBox(20f, 20f, 30f, 30f, 0.7f)
        assertEquals(
            listOf(best, separate),
            suppressOverlappingTextBoxes(listOf(duplicate, separate, best), 0.45f),
        )
    }
}

package ru.landilf.memeorganizer.data.ml

import org.junit.Assert.assertEquals
import org.junit.Test

class ChronologicalTrackAccumulatorTest {
    private fun event(text: String, ms: Long, confidence: Float = 0.9f) =
        OcrTrackEvent(text, ms, confidence)

    @Test
    fun matchesReferenceSequenceAndPreservesTrackStart() {
        val result =
            ChronologicalTrackAccumulator()
                .assemble(
                    listOf(
                        event("мы", 0),
                        event("мы один человек", 600, 0.92f),
                        event("привот мир", 2200, 0.72f),
                        event("привет мир", 2800, 0.97f),
                        event("вторая фраза", 3300, 0.95f),
                        event("привет мир", 4000, 0.91f),
                    )
                )
        assertEquals(
            listOf("мы один человек", "привет мир", "вторая фраза", "привет мир"),
            result.map { it.text },
        )
        assertEquals(listOf(0L, 2200L, 3300L, 4000L), result.map { it.timestampMs })
    }

    @Test
    fun windowIsAnchoredToStartAndContainmentPrefersLongerText() {
        val result =
            ChronologicalTrackAccumulator()
                .assemble(
                    listOf(
                        event("hello", 0, 0.99f),
                        event("hello world", 1500, 0.5f),
                        event("hello world again", 1501, 0.6f),
                    )
                )
        assertEquals(listOf("hello world", "hello world again"), result.map { it.text })
    }
}

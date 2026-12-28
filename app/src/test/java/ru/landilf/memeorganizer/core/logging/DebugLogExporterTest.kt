package ru.landilf.memeorganizer.core.logging

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.landilf.memeorganizer.data.storage.entities.search.ExtractedTextChunkEntity

class DebugLogExporterTest {
    private val speech =
        ExtractedTextChunkEntity(
            memeId = 1,
            source = "asr",
            timestampMs = 1234L,
            text = "один\nдва",
            modelReleaseTag = "v1",
            createdAtMillis = 5678L,
        )

    @Test
    fun transcriptFitsOneLineAndPreservesTimestampAndMetadata() {
        val line = speech.exportLine("hash")
        assertEquals(1, line.lines().size)
        val json = JSONObject(line)
        assertEquals("hash", json.getString("file_hash"))
        assertEquals("asr", json.getString("source"))
        assertEquals(1234L, json.getLong("timestamp_ms"))
        assertEquals(speech.text, json.getString("text"))
        assertEquals("v1", json.getString("model_release_tag"))
        assertEquals(5678L, json.getLong("created_at_ms"))
    }

    @Test
    fun missingTimestampIsExplicitlyNullForBothSources() {
        for (source in listOf("ocr", "asr")) {
            val json =
                JSONObject(speech.copy(source = source, timestampMs = null).exportLine("hash"))
            assertTrue(json.has("timestamp_ms") && json.isNull("timestamp_ms"))
            assertEquals(source, json.getString("source"))
        }
    }
}

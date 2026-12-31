package ru.landilf.memeorganizer.data.logging

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeEntity
import ru.landilf.memeorganizer.data.storage.entities.search.ExtractedTextChunkEntity

class DebugLogExporterTest {
    @get:Rule val media = TemporaryFolder()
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

    private fun meme(id: Long) =
        MemeEntity(id, "имя\n$id", "image", "image/png", 0, "hash$id", "$id.png")

    private suspend fun bundle(
        memes: List<MemeEntity>,
        read: suspend (List<Long>, String) -> List<ExtractedTextChunkEntity>,
    ): Map<String, ByteArray> {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { it.writeLibraryEntries(memes, media.root, read) }
        return ZipInputStream(ByteArrayInputStream(bytes.toByteArray())).use { zip ->
            buildMap {
                while (true) {
                    val entry = zip.nextEntry ?: break
                    put(entry.name, zip.readBytes())
                }
            }
        }
    }

    @Test
    fun batchesEachSourceAndKeepsHashesAcrossPageBoundary() = runTest {
        val memes = (1L..251L).map { meme(it * 2) }
        val calls = mutableListOf<Pair<String, List<Long>>>()
        val files =
            bundle(memes) { ids, source ->
                calls.add(source to ids)
                if (source == "ocr") emptyList()
                else ids.filter { it >= 500 }.map { speech.copy(memeId = it) }
            }
        val pages = memes.map { it.id }.chunked(250)
        assertEquals(listOf("ocr", "asr").flatMap { src -> pages.map { src to it } }, calls)
        assertTrue(files.getValue("ocr_text.jsonl").isEmpty())
        val lines = files.getValue("asr_text.jsonl").decodeToString().trimEnd().lines()
        assertEquals(
            listOf("hash500", "hash502"),
            lines.map { JSONObject(it).getString("file_hash") },
        )
        assertEquals(251, files.getValue("memes.jsonl").decodeToString().count { it == '\n' })
    }

    @Test
    fun metadataDescribesPresentAndMissingMediaInLibraryOrder() = runTest {
        val content = ByteArray(150_000) { it.toByte() }
        media.newFile("2.png").writeBytes(content)
        val files = bundle(listOf(meme(1), meme(2))) { _, _ -> emptyList() }
        assertEquals(
            listOf("ocr_text.jsonl", "asr_text.jsonl", "media/hash2", "memes.jsonl"),
            files.keys.toList(),
        )
        assertTrue(content.contentEquals(files.getValue("media/hash2")))
        val rows =
            files.getValue("memes.jsonl").decodeToString().trimEnd().lines().map(::JSONObject)
        assertEquals(listOf(false, true), rows.map { it.getBoolean("included") })
        assertEquals(listOf(1L, 2L), rows.map { it.getLong("meme_id") })
        assertEquals(meme(2).fileName, rows.last().getString("file_name"))
        assertEquals("hash2", rows.last().getString("file_hash"))
        assertEquals("image/png", rows.last().getString("mime_type"))
    }

    @Test
    fun emptyLibraryWritesEmptyEntriesWithoutQueries() = runTest {
        val files = bundle(emptyList()) { _, _ -> error("Unexpected query") }
        assertEquals(listOf("ocr_text.jsonl", "asr_text.jsonl", "memes.jsonl"), files.keys.toList())
        assertTrue(files.values.all { it.isEmpty() })
    }

    @Test
    fun cancellationStopsBeforeReadingNextPage() = runTest {
        var calls = 0
        val export = async {
            bundle((1L..251L).map(::meme)) { _, _ ->
                calls++
                currentCoroutineContext().cancel()
                emptyList()
            }
        }
        try {
            export.await()
            error("Expected cancellation")
        } catch (_: CancellationException) {
            assertEquals(1, calls)
        }
    }
}

package ru.landilf.memeorganizer.data.indexing

import org.junit.Assert.*
import org.junit.Test
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingStatus

class IndexingCompletionTest {
    @Test
    fun onlyThirdProcessingFailureIsTerminal() {
        for (prior in 0..2) {
            val result = IndexingCompletion.failure(prior, IllegalStateException("x".repeat(400)))
            assertEquals(prior + 1, result.attempts)
            assertEquals("IllegalStateException: " + "x".repeat(200), result.reason)
            assertEquals(
                if (prior == 2) MediaIndexingStatus.Failed else MediaIndexingStatus.Pending,
                result.status,
            )
        }
    }

    @Test
    fun successPreservesFailuresAndChecksReleaseWhenRecording() {
        var active = "v1"
        val result = IndexingCompletion.success(2, "v1") { active }
        assertEquals(MediaIndexingStatus.Partial, result.status)
        assertEquals(2, result.attempts)
        assertNull(result.reason)
        assertEquals("v1", result.releaseTag())
        active = "v2"
        assertNull(result.releaseTag())
    }
}

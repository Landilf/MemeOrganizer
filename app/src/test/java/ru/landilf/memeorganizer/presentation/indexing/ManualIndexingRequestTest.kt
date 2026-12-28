package ru.landilf.memeorganizer.presentation.indexing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingStatus

class ManualIndexingRequestTest {
    @Test
    fun selectionIncludesEverySelectedMeme() {
        val statuses = mapOf(1L to MediaIndexingStatus.Failed, 2L to MediaIndexingStatus.Partial)
        assertEquals(
            ManualIndexingRequest(listOf(1L, 2L), onlyIncomplete = false),
            createManualIndexingRequest(listOf(1L, 2L, 2L), statuses, selectedOnly = true),
        )
    }

    @Test
    fun targetsFailuresAndUnprocessedInsideCurrentScope() {
        val statuses =
            mapOf(
                1L to MediaIndexingStatus.Failed,
                3L to MediaIndexingStatus.Pending,
                4L to MediaIndexingStatus.Partial,
                5L to MediaIndexingStatus.Done,
                6L to MediaIndexingStatus.Failed,
            )
        assertEquals(
            ManualIndexingRequest(listOf(1L, 2L, 3L), onlyIncomplete = true),
            createManualIndexingRequest(
                listOf(1L, 2L, 3L, 4L, 5L, 2L),
                statuses,
                selectedOnly = false,
            ),
        )
    }

    @Test
    fun reprocessesScopeWhenNothingIsIncomplete() {
        assertEquals(
            ManualIndexingRequest(listOf(4L, 5L), onlyIncomplete = false),
            createManualIndexingRequest(
                listOf(4L, 5L),
                mapOf(4L to MediaIndexingStatus.Partial, 5L to MediaIndexingStatus.Done),
                selectedOnly = false,
            ),
        )
        assertNull(createManualIndexingRequest(emptyList(), emptyMap(), selectedOnly = false))
    }
}

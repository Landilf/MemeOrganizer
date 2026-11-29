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
            ManualIndexingRequest(listOf(1L, 2L), onlyFailed = false),
            createManualIndexingRequest(listOf(1L, 2L, 2L), statuses, selectedOnly = true)
        )
    }

    @Test
    fun retriesOnlyFailuresInsideCurrentScope() {
        val statuses = mapOf(1L to MediaIndexingStatus.Failed, 3L to MediaIndexingStatus.Failed)
        assertEquals(
            ManualIndexingRequest(listOf(1L), onlyFailed = true),
            createManualIndexingRequest(listOf(1L, 2L), statuses, selectedOnly = false)
        )
        assertEquals(
            ManualIndexingRequest(listOf(2L), onlyFailed = false),
            createManualIndexingRequest(listOf(2L), statuses, selectedOnly = false)
        )
        assertNull(createManualIndexingRequest(emptyList(), statuses, selectedOnly = false))
    }
}

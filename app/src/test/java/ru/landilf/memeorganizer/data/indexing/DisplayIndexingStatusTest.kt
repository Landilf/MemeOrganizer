package ru.landilf.memeorganizer.data.indexing

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingStatus

class DisplayIndexingStatusTest {
    @Test
    fun `compares completed processing with active model`() {
        assertEquals(
            MediaIndexingStatus.Partial,
            displayIndexingStatus(MediaIndexingStatus.Partial, "v1", "v1"),
        )
        assertEquals(
            MediaIndexingStatus.Outdated,
            displayIndexingStatus(MediaIndexingStatus.Partial, "v1", "v2"),
        )
        assertEquals(
            MediaIndexingStatus.VersionUnknown,
            displayIndexingStatus(MediaIndexingStatus.Partial, null, "v2"),
        )
        assertEquals(
            MediaIndexingStatus.Partial,
            displayIndexingStatus(MediaIndexingStatus.Partial, "v1", null),
        )
    }

    @Test
    fun `active and failed work keeps its status`() {
        assertEquals(
            MediaIndexingStatus.Pending,
            displayIndexingStatus(MediaIndexingStatus.Pending, "v1", "v2"),
        )
        assertEquals(
            MediaIndexingStatus.Running,
            displayIndexingStatus(MediaIndexingStatus.Running, null, "v2"),
        )
        assertEquals(
            MediaIndexingStatus.Failed,
            displayIndexingStatus(MediaIndexingStatus.Failed, "v1", "v2"),
        )
        assertEquals(
            MediaIndexingStatus.VersionUnknown,
            displayIndexingStatus(MediaIndexingStatus.Done, null, "v2"),
        )
    }
}

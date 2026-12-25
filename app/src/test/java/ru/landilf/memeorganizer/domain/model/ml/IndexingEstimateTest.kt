package ru.landilf.memeorganizer.domain.model.ml

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IndexingEstimateTest {
    @Test
    fun usesTypeAndVideoDurationForRemainingQueue() {
        val samples =
            listOf(
                EstimateSample(EstimateMediaKind.Image, null, 2_000),
                EstimateSample(EstimateMediaKind.Gif, null, 6_000),
                EstimateSample(EstimateMediaKind.Video, 10_000, 20_000),
            )
        val items =
            listOf(
                EstimateItem(EstimateMediaKind.Image, null, null),
                EstimateItem(EstimateMediaKind.Gif, null, null),
                EstimateItem(EstimateMediaKind.Video, 30_000, null),
            )
        assertEquals(68_000L, estimateIndexingRemaining(items, samples, null, 0))
    }

    @Test
    fun accountsForParallelActiveFilesAndUnknownTypes() {
        val items =
            listOf(
                EstimateItem(EstimateMediaKind.Image, null, 1_000),
                EstimateItem(EstimateMediaKind.Video, null, 1_000),
                EstimateItem(EstimateMediaKind.Gif, null, null),
            )
        val samples = listOf(EstimateSample(EstimateMediaKind.Image, null, 4_000))
        assertEquals(3_000L, estimateIndexingRemaining(items, samples, 2_000, 2_000))
        assertNull(estimateIndexingRemaining(items, samples, null, 2_000))
    }

    @Test
    fun keepsSlowActiveFileNonzeroAndHandlesEmptyQueue() {
        val item = EstimateItem(EstimateMediaKind.Image, null, 0)
        assertEquals(1_000L, estimateIndexingRemaining(listOf(item), emptyList(), 4_000, 20_000))
        assertEquals(0L, estimateIndexingRemaining(emptyList(), emptyList(), null, 20_000))
    }
}

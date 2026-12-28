package ru.landilf.memeorganizer.domain.model.ml

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaIndexingProgressTest {
    @Test
    fun aggregatesActiveRunsAndEstimatesRemainingTime() {
        val progress =
            requireNotNull(
                MediaIndexingProgress.from(
                    listOf(
                        MediaIndexingRun(
                            id = 1,
                            startedAtMillis = 100,
                            totalCount = 4,
                            completedCount = 1,
                            failedCount = 0,
                            totalDurationMillis = 1_000,
                            finishedAtMillis = null,
                        ),
                        MediaIndexingRun(
                            id = 2,
                            startedAtMillis = 200,
                            totalCount = 2,
                            completedCount = 0,
                            failedCount = 1,
                            totalDurationMillis = 3_000,
                            finishedAtMillis = null,
                        ),
                    )
                )
            )

        assertEquals(6, progress.totalCount)
        assertEquals(2, progress.processedCount)
        assertEquals(1, progress.failedCount)
        assertEquals(100, progress.startedAtMillis)
        assertEquals(2_000L, progress.averageItemDurationMillis)
        assertEquals(7_500L, progress.estimatedRemainingMillis(1_000, listOf(500)))
        assertEquals(3_500L, progress.estimatedRemainingMillis(1_000, listOf(500, 500)))
    }

    @Test
    fun returnsNullWithoutActiveRuns() {
        assertNull(MediaIndexingProgress.from(emptyList()))
    }

    @Test
    fun keepsEstimatingForSlowFilesAndBetweenWorkers() {
        val progress = MediaIndexingProgress(3, 1, 0, 0, 2_000)
        assertEquals(3_500L, progress.estimatedRemainingMillis(1_500, listOf(1_000)))
        assertEquals(2_500L, progress.estimatedRemainingMillis(2_500, listOf(1_000)))
        assertEquals(2_500L, progress.estimatedRemainingMillis(3_000, listOf(1_000)))
        assertEquals(2_500L, progress.estimatedRemainingMillis(6_000, listOf(1_000)))
        assertEquals(4_000L, progress.estimatedRemainingMillis(2_500, emptyList()))
        assertEquals(1_500L, progress.estimatedRemainingMillis(1_500, listOf(1_000, 1_000, 1_000)))
    }

    @Test
    fun cannotEstimateBeforeFirstCompletedFile() {
        val progress = MediaIndexingProgress(1, 0, 0, 0, 0)
        assertNull(progress.estimatedRemainingMillis(1_000, listOf(0)))
    }

    @Test
    fun excludesPausedTimeFromElapsedDuration() {
        val run =
            MediaIndexingRun(
                id = 1,
                startedAtMillis = 1_000,
                totalCount = 1,
                completedCount = 0,
                failedCount = 0,
                totalDurationMillis = 0,
                finishedAtMillis = null,
                pausedAtMillis = 4_000,
                totalPausedDurationMillis = 500,
            )

        assertEquals(2_500L, run.elapsedMillis(8_000))
        val progress = requireNotNull(MediaIndexingProgress.from(listOf(run)))
        assertEquals(2_500L, progress.elapsedMillis(8_000))
        assertEquals(true, progress.isPaused)
    }

    @Test
    fun finishedRunStopsCountingTimeAndIncludesFailedAttemptsInAverage() {
        val run =
            MediaIndexingRun(
                id = 1,
                startedAtMillis = 100,
                totalCount = 3,
                completedCount = 2,
                failedCount = 1,
                totalDurationMillis = 1200,
                finishedAtMillis = 1100,
                totalPausedDurationMillis = 300,
            )
        assertEquals(700L, run.elapsedMillis(5000))
        assertEquals(400L, run.averageItemDurationMillis)
    }

    @Test
    fun overlappingRunsDoNotCountSharedPauseTwice() {
        val first =
            MediaIndexingRun(
                id = 1,
                startedAtMillis = 100,
                totalCount = 2,
                completedCount = 1,
                failedCount = 0,
                totalDurationMillis = 150,
                finishedAtMillis = null,
                pausedAtMillis = 800,
                totalPausedDurationMillis = 200,
            )
        val second = first.copy(id = 2, startedAtMillis = 200)
        val progress = requireNotNull(MediaIndexingProgress.from(listOf(second, first)))
        assertEquals(500L, progress.elapsedMillis(1000))
        assertEquals(500L, progress.elapsedMillis(5000))
    }

    @Test
    fun queuedItemsGoToTheWorkerThatWillFinishFirst() {
        val progress =
            MediaIndexingProgress(
                totalCount = 4,
                completedCount = 1,
                failedCount = 0,
                startedAtMillis = 0,
                totalDurationMillis = 1000,
            )
        // Two workers have 800 and 400 ms left. The last item starts after 400 ms.
        assertEquals(1400L, progress.estimatedRemainingMillis(2000, listOf(1800L, 1400L)))
        assertEquals(1400L, progress.estimatedRemainingMillis(2000, listOf(1400L, 1800L)))
    }

    @Test
    fun estimateSaturatesInsteadOfWrappingToNegativeTime() {
        val progress =
            MediaIndexingProgress(
                totalCount = 3,
                completedCount = 1,
                failedCount = 0,
                startedAtMillis = 0,
                totalDurationMillis = Long.MAX_VALUE / 2 + 1,
            )
        assertEquals(Long.MAX_VALUE, progress.estimatedRemainingMillis(0, emptyList()))
    }
}

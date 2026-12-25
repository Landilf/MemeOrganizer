package ru.landilf.memeorganizer.domain.model.ml

data class MediaIndexingRun(
    val id: Long,
    val startedAtMillis: Long,
    val totalCount: Int,
    val completedCount: Int,
    val failedCount: Int,
    val totalDurationMillis: Long,
    val finishedAtMillis: Long?,
    val cancelledAtMillis: Long? = null,
    val pausedAtMillis: Long? = null,
    val totalPausedDurationMillis: Long = 0,
) {
    val processedCount: Int
        get() = completedCount + failedCount

    val isActive: Boolean
        get() = finishedAtMillis == null

    val isCancelled: Boolean
        get() = cancelledAtMillis != null

    val averageItemDurationMillis: Long?
        get() = totalDurationMillis.takeIf { processedCount > 0 }?.div(processedCount)

    fun elapsedMillis(nowMillis: Long): Long {
        val endMillis = finishedAtMillis ?: nowMillis
        val ongoingPause = pausedAtMillis?.let { nowMillis - it } ?: 0
        return (endMillis - startedAtMillis - totalPausedDurationMillis - ongoingPause)
            .coerceAtLeast(0)
    }
}

data class MediaIndexingProgress(
    val totalCount: Int,
    val completedCount: Int,
    val failedCount: Int,
    val startedAtMillis: Long,
    val totalDurationMillis: Long,
    val pausedAtMillis: Long? = null,
    val totalPausedDurationMillis: Long = 0,
) {
    val processedCount: Int
        get() = completedCount + failedCount

    val remainingCount: Int
        get() = (totalCount - processedCount).coerceAtLeast(0)

    val fraction: Float
        get() = if (totalCount == 0) 0f else processedCount.toFloat() / totalCount

    val averageItemDurationMillis: Long?
        get() = totalDurationMillis.takeIf { processedCount > 0 }?.div(processedCount)

    val isPaused: Boolean
        get() = pausedAtMillis != null

    fun estimatedRemainingMillis(nowMillis: Long, activeStartedAtMillis: List<Long>): Long? {
        if (remainingCount == 0) return 0
        val average = averageItemDurationMillis?.takeIf { it > 0 } ?: return null
        val slots =
            activeStartedAtMillis
                .sorted()
                .take(remainingCount)
                .map { startedAt ->
                    val elapsed = (nowMillis - startedAt).coerceAtLeast(0)
                    // A slow file can exceed the mean; keep a conservative nonzero estimate for it.
                    (average - elapsed).coerceAtLeast((average / 4).coerceAtLeast(1))
                }
                .toMutableList()
        // Between workers the exact concurrency is unknown, so assume one available slot.
        if (slots.isEmpty()) slots.add(average)
        repeat(remainingCount - slots.size) {
            val next = slots.indices.minBy { slots[it] }
            slots[next] =
                if (slots[next] > Long.MAX_VALUE - average) Long.MAX_VALUE
                else slots[next] + average
        }
        return slots.maxOrNull()
    }

    fun elapsedMillis(nowMillis: Long): Long {
        val ongoingPause = pausedAtMillis?.let { nowMillis - it } ?: 0
        return (nowMillis - startedAtMillis - totalPausedDurationMillis - ongoingPause)
            .coerceAtLeast(0)
    }

    companion object {
        fun from(runs: List<MediaIndexingRun>): MediaIndexingProgress? {
            if (runs.isEmpty()) return null
            return MediaIndexingProgress(
                totalCount = runs.sumOf(MediaIndexingRun::totalCount),
                completedCount = runs.sumOf(MediaIndexingRun::completedCount),
                failedCount = runs.sumOf(MediaIndexingRun::failedCount),
                startedAtMillis = runs.minOf(MediaIndexingRun::startedAtMillis),
                totalDurationMillis = runs.sumOf(MediaIndexingRun::totalDurationMillis),
                pausedAtMillis = runs.mapNotNull(MediaIndexingRun::pausedAtMillis).minOrNull(),
                totalPausedDurationMillis = runs.maxOf(MediaIndexingRun::totalPausedDurationMillis),
            )
        }
    }
}

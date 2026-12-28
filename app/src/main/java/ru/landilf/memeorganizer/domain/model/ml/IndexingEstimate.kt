package ru.landilf.memeorganizer.domain.model.ml

enum class EstimateMediaKind {
    Image,
    Gif,
    Video,
    Other,
}

data class EstimateItem(
    val kind: EstimateMediaKind,
    val durationMillis: Long?,
    val startedAtMillis: Long?,
)

data class EstimateSample(
    val kind: EstimateMediaKind,
    val durationMillis: Long?,
    val processingMillis: Long,
)

/** Estimates active work and distributes queued items among the currently visible workers. */
fun estimateIndexingRemaining(
    items: List<EstimateItem>,
    samples: List<EstimateSample>,
    fallbackMillis: Long?,
    now: Long,
): Long? {
    if (items.isEmpty()) return 0
    val valid = samples.filter { it.processingMillis > 0 }
    fun estimate(item: EstimateItem): Long? {
        val sameKind = valid.filter { it.kind == item.kind }
        val videoSamples = sameKind.filter { (it.durationMillis ?: 0) > 0 }
        if (
            item.kind == EstimateMediaKind.Video &&
                (item.durationMillis ?: 0) > 0 &&
                videoSamples.isNotEmpty()
        ) {
            val totalMedia = videoSamples.sumOf { it.durationMillis!!.toDouble() }
            val rate = videoSamples.sumOf { it.processingMillis.toDouble() } / totalMedia
            return (rate * item.durationMillis!!).coerceIn(1.0, Long.MAX_VALUE.toDouble()).toLong()
        }
        if (sameKind.isNotEmpty())
            return (sameKind.sumOf { it.processingMillis.toDouble() } / sameKind.size)
                .toLong()
                .coerceAtLeast(1)
        return fallbackMillis?.takeIf { it > 0 }
    }
    val predicted = items.map { item -> estimate(item)?.let { item to it } ?: return null }
    val active = predicted.filter { it.first.startedAtMillis != null }
    val slots =
        active
            .map { (item, expected) ->
                val elapsed = (now - item.startedAtMillis!!).coerceAtLeast(0)
                (expected - elapsed).coerceAtLeast((expected / 4).coerceAtLeast(1))
            }
            .toMutableList()
    if (slots.isEmpty()) slots.add(0)
    predicted
        .filter { it.first.startedAtMillis == null }
        .forEach { (_, expected) ->
            val index = slots.indices.minBy { slots[it] }
            slots[index] =
                if (slots[index] > Long.MAX_VALUE - expected) Long.MAX_VALUE
                else slots[index] + expected
        }
    return slots.maxOrNull()
}

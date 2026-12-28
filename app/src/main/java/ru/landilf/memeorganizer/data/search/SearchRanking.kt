package ru.landilf.memeorganizer.data.search

internal data class SearchRanking(
    val ranked: List<Int>,
    val normalizedDenseByIndex: Map<Int, Float>,
    val normalizedBm25ByIndex: Map<Int, Float>,
    val finalScores: Map<Int, Float>,
    val displayedRanks: Map<Int, Int>,
)

internal fun rankSearchResults(
    relevantIndexes: List<Int>,
    denseScores: List<Float>,
    bm25Scores: List<Float>,
    denseWeight: Float,
    bm25Weight: Float,
): SearchRanking {
    val normalizedDense = minMax(relevantIndexes.map(denseScores::get))
    val normalizedBm25 = minMax(relevantIndexes.map(bm25Scores::get))
    val normalizedDenseByIndex = relevantIndexes.zip(normalizedDense).toMap()
    val normalizedBm25ByIndex = relevantIndexes.zip(normalizedBm25).toMap()
    val finalScores =
        relevantIndexes.indices.associate { position ->
            relevantIndexes[position] to
                (denseWeight * normalizedDense[position] + bm25Weight * normalizedBm25[position])
        }
    val ranked = relevantIndexes.sortedByDescending { index -> requireNotNull(finalScores[index]) }
    val displayedRanks = ranked.mapIndexed { position, index -> index to position + 1 }.toMap()
    return SearchRanking(
        ranked,
        normalizedDenseByIndex,
        normalizedBm25ByIndex,
        finalScores,
        displayedRanks,
    )
}

private fun minMax(scores: List<Float>): List<Float> {
    val min = scores.minOrNull() ?: return emptyList()
    val max = scores.maxOrNull() ?: return emptyList()
    if (max == min) return List(scores.size) { 0f }
    return scores.map { (it - min) / (max - min) }
}

package ru.landilf.memeorganizer.presentation.indexing

import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingStatus

internal data class ManualIndexingRequest(val memeIds: List<Long>, val onlyFailed: Boolean)

internal fun createManualIndexingRequest(
    memeIds: Collection<Long>,
    statuses: Map<Long, MediaIndexingStatus>,
    selectedOnly: Boolean
): ManualIndexingRequest? {
    val candidates = memeIds.distinct()
    val failed = candidates.filter { statuses[it] == MediaIndexingStatus.Failed }
    val onlyFailed = !selectedOnly && failed.isNotEmpty()
    val targets = if (onlyFailed) failed else candidates
    return targets.takeIf { it.isNotEmpty() }?.let { ManualIndexingRequest(it, onlyFailed) }
}

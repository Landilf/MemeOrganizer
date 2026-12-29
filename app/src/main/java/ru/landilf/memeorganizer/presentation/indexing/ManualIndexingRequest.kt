package ru.landilf.memeorganizer.presentation.indexing

import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingStatus

internal data class ManualIndexingRequest(val memeIds: List<Long>, val onlyIncomplete: Boolean)

internal fun createManualIndexingRequest(
    memeIds: Collection<Long>,
    statuses: Map<Long, MediaIndexingStatus>,
    selectedOnly: Boolean,
): ManualIndexingRequest? {
    val candidates = memeIds.distinct()
    val incomplete =
        candidates.filter {
            statuses[it] == null ||
                statuses[it] == MediaIndexingStatus.Pending ||
                statuses[it] == MediaIndexingStatus.Failed
        }
    val onlyIncomplete = !selectedOnly && incomplete.isNotEmpty()
    val targets = if (onlyIncomplete) incomplete else candidates
    return targets.takeIf { it.isNotEmpty() }?.let { ManualIndexingRequest(it, onlyIncomplete) }
}

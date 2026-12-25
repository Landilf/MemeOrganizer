package ru.landilf.memeorganizer.domain.model.ml

/** Measurements for one video's ASR stage, recorded in the matching indexing event. */
data class AsrIndexingMetrics(
    var runtimeAvailable: Boolean,
    var audioTrackFound: Boolean? = null,
    var audioDecodeMs: Long? = null,
    var inferenceMs: Long? = null,
    var audioChunkCount: Int = 0,
    var textChunkCount: Int = 0,
    var textCharacterCount: Int = 0,
    var totalMs: Long? = null,
    var modelOpenMs: Long? = null,
)

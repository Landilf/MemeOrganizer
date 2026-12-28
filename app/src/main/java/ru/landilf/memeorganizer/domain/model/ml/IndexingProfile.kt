package ru.landilf.memeorganizer.domain.model.ml

/** Mutable measurements owned by one indexing attempt. Durations are milliseconds. */
class IndexingProfile {
    var ocr: OcrProfile? = null
    var asr: AsrIndexingMetrics? = null
    var textEncoderMs: Long? = null
    var textModelOpenMs: Long? = null
    var databaseWriteMs: Long? = null
    var stage: String = "ocr"
}

class OcrProfile {
    var modelOpenMs: Long? = null
    var detectorMs: Long? = null
    var recognizerMs: Long? = null
    var totalMs: Long? = null
    var frames: Int = 0
    var textBlocks: Int = 0
    var recognizerCacheHits: Int = 0
    var detectorStats: OcrDetectorStats? = null
}

/** Aggregates YOLO output across frames without retaining media or recognized text. */
class OcrDetectorStats {
    var threshold: Float? = null
        private set

    var maxRawScore: Float? = null
        private set

    var aboveThreshold: Long = 0
        private set

    var validBoxes: Long = 0
        private set

    var afterNms: Long = 0
        private set

    var maxAfterNms: Float? = null
        private set

    fun recordScore(score: Float, threshold: Float) {
        this.threshold = threshold
        if (!score.isFinite() || score !in 0f..1f) return
        maxRawScore = maxOf(maxRawScore ?: score, score)
        if (score >= threshold) aboveThreshold++
    }

    fun recordBoxes(validCount: Int, remainingScores: List<Float>) {
        validBoxes += validCount
        afterNms += remainingScores.size
        remainingScores.maxOrNull()?.let { maxAfterNms = maxOf(maxAfterNms ?: it, it) }
    }
}

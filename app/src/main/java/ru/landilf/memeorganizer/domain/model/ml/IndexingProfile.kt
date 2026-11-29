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
}

package ru.landilf.memeorganizer.data.logging

import javax.inject.Inject
import javax.inject.Singleton
import org.json.JSONObject
import ru.landilf.memeorganizer.core.logging.LightLogStore
import ru.landilf.memeorganizer.data.ml.TextModelPackage
import ru.landilf.memeorganizer.data.storage.dao.MemeDao
import ru.landilf.memeorganizer.domain.model.ml.AsrIndexingMetrics
import ru.landilf.memeorganizer.domain.model.ml.IndexingProfile

/** Writes one exportable diagnostic event for a single media-indexing attempt. */
@Singleton
class IndexingEventLogger
@Inject
constructor(private val memeDao: MemeDao, private val lightLog: LightLogStore) {
    suspend fun record(
        memeId: Long,
        modelPackage: TextModelPackage,
        textEncoderMs: Long?,
        databaseWriteMs: Long?,
        totalMs: Long,
        status: String,
        errorType: String? = null,
        asrMetrics: AsrIndexingMetrics? = null,
        profile: IndexingProfile? = null,
    ) {
        val meme = memeDao.getById(memeId) ?: return
        val ocr = profile?.ocr
        val ocrInferenceMs =
            if (ocr?.detectorMs != null || ocr?.recognizerMs != null) {
                (ocr?.detectorMs ?: 0) + (ocr?.recognizerMs ?: 0)
            } else null
        lightLog.record(
            "indexing_event",
            JSONObject()
                .put("file_hash", meme.contentHash)
                .put("model_release_tag", modelPackage.releaseTag)
                .put("media_type", meme.mediaType)
                .put(
                    "stats",
                    JSONObject()
                        .put("asr_audio_chunks", asrMetrics?.audioChunkCount ?: JSONObject.NULL)
                        .put("asr_text_chunks", asrMetrics?.textChunkCount ?: JSONObject.NULL)
                        .put("asr_characters", asrMetrics?.textCharacterCount ?: JSONObject.NULL)
                        .put("ocr_frames", ocr?.frames ?: JSONObject.NULL)
                        .put("ocr_text_blocks", ocr?.textBlocks ?: JSONObject.NULL)
                        .put(
                            "ocr_recognizer_cache_hits",
                            ocr?.recognizerCacheHits ?: JSONObject.NULL,
                        ),
                )
                .put(
                    "step_latency_ms",
                    JSONObject()
                        .put("extract_media", asrMetrics?.audioDecodeMs ?: JSONObject.NULL)
                        .put("asr", asrMetrics?.inferenceMs ?: JSONObject.NULL)
                        .put("text_encode", textEncoderMs ?: JSONObject.NULL)
                        .put("ocr", ocr?.totalMs ?: JSONObject.NULL),
                )
                .put(
                    "model_latency_ms",
                    JSONObject()
                        .put("text_encoder", textEncoderMs ?: JSONObject.NULL)
                        .put("visual_encoder", JSONObject.NULL)
                        .put("ocr_engine", ocrInferenceMs ?: JSONObject.NULL)
                        .put("asr_engine", asrMetrics?.inferenceMs ?: JSONObject.NULL)
                        .put("reranker", JSONObject.NULL),
                )
                .put(
                    "ocr",
                    JSONObject()
                        .put(
                            "detector_architecture",
                            modelPackage.components["ocr_det"]?.architecture ?: JSONObject.NULL,
                        )
                        .put("model_open_ms", ocr?.modelOpenMs ?: JSONObject.NULL)
                        .put("detector_ms", ocr?.detectorMs ?: JSONObject.NULL)
                        .put("recognizer_ms", ocr?.recognizerMs ?: JSONObject.NULL)
                        .put(
                            "detector_confidence_threshold",
                            ocr?.detectorStats?.threshold ?: JSONObject.NULL,
                        )
                        .put(
                            "detector_max_raw_score",
                            ocr?.detectorStats?.maxRawScore ?: JSONObject.NULL,
                        )
                        .put(
                            "detector_above_threshold",
                            ocr?.detectorStats?.aboveThreshold ?: JSONObject.NULL,
                        )
                        .put(
                            "detector_valid_boxes",
                            ocr?.detectorStats?.validBoxes ?: JSONObject.NULL,
                        )
                        .put(
                            "detector_boxes_after_nms",
                            ocr?.detectorStats?.afterNms ?: JSONObject.NULL,
                        )
                        .put(
                            "detector_max_score_after_nms",
                            ocr?.detectorStats?.maxAfterNms ?: JSONObject.NULL,
                        )
                        .put("total_ms", ocr?.totalMs ?: JSONObject.NULL),
                )
                .put(
                    "text_encoder",
                    JSONObject().put("model_open_ms", profile?.textModelOpenMs ?: JSONObject.NULL),
                )
                .put(
                    "asr",
                    JSONObject()
                        .put("runtime_available", asrMetrics?.runtimeAvailable ?: JSONObject.NULL)
                        .put("audio_track_found", asrMetrics?.audioTrackFound ?: JSONObject.NULL)
                        .put("audio_decode_ms", asrMetrics?.audioDecodeMs ?: JSONObject.NULL)
                        .put("model_open_ms", asrMetrics?.modelOpenMs ?: JSONObject.NULL)
                        .put("inference_ms", asrMetrics?.inferenceMs ?: JSONObject.NULL)
                        .put("audio_chunk_count", asrMetrics?.audioChunkCount ?: JSONObject.NULL)
                        .put("text_chunk_count", asrMetrics?.textChunkCount ?: JSONObject.NULL)
                        .put(
                            "text_character_count",
                            asrMetrics?.textCharacterCount ?: JSONObject.NULL,
                        )
                        .put("total_ms", asrMetrics?.totalMs ?: JSONObject.NULL),
                )
                .put("database_write_ms", databaseWriteMs ?: JSONObject.NULL)
                .put("total_ms", totalMs)
                .put("status", status)
                .put(
                    "error_stage",
                    if (errorType != null) profile?.stage ?: JSONObject.NULL else JSONObject.NULL,
                )
                .put("error_type", errorType ?: JSONObject.NULL),
        )
    }
}

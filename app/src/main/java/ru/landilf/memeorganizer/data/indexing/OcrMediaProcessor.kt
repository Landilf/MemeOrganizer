package ru.landilf.memeorganizer.data.indexing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Movie
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import ru.landilf.memeorganizer.core.media.findVideoDurationMs
import ru.landilf.memeorganizer.data.ml.ChronologicalTrackAccumulator
import ru.landilf.memeorganizer.data.ml.OcrImageLoader
import ru.landilf.memeorganizer.data.ml.OcrTrackEvent
import ru.landilf.memeorganizer.data.ml.OnnxOcrEngine
import ru.landilf.memeorganizer.data.ml.TextModelPackage
import ru.landilf.memeorganizer.data.storage.dao.ExtractedTextChunkDao
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeEntity
import ru.landilf.memeorganizer.data.storage.entities.search.ExtractedTextChunkEntity
import ru.landilf.memeorganizer.domain.model.ml.ExtractedTextSource
import ru.landilf.memeorganizer.domain.model.ml.OcrImage
import ru.landilf.memeorganizer.domain.model.ml.OcrProfile
import ru.landilf.memeorganizer.domain.repository.AppSettingsRepository

@Singleton
class OcrMediaProcessor
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val extractedTextChunkDao: ExtractedTextChunkDao,
    private val settings: AppSettingsRepository,
) {
    suspend fun process(
        meme: MemeEntity,
        modelPackage: TextModelPackage,
        profile: OcrProfile,
    ): Boolean {
        val video = meme.mimeType.startsWith("video/")
        val yolo = modelPackage.components["ocr_det"]?.architecture == "yolo11n-text"
        if (video && !yolo) {
            extractedTextChunkDao.deleteForMemeAndSource(
                meme.id,
                ExtractedTextSource.Ocr.storageValue,
            )
            return false
        }
        if (!video && !meme.mimeType.startsWith("image/")) return false
        val startedAt = android.os.SystemClock.elapsedRealtime()
        try {
            val file = File(context.filesDir, "memes/${meme.storedFileName}")
            val openStartedAt = android.os.SystemClock.elapsedRealtime()
            val engine =
                try {
                    OnnxOcrEngine.open(modelPackage, profile)
                } finally {
                    profile.modelOpenMs = android.os.SystemClock.elapsedRealtime() - openStartedAt
                } ?: return false
            try {
                val blocks = linkedMapOf<String, Pair<Long?, String>>()
                val tracking =
                    modelPackage.components["ocr_det"]?.trackAccumulation.takeIf { video }
                val events = mutableListOf<OcrTrackEvent>()
                suspend fun processFrame(image: OcrImage, timestampMs: Long?) {
                    currentCoroutineContext().ensureActive()
                    profile.frames++
                    engine.recognize(image).forEach { block ->
                        if (tracking != null && timestampMs != null) {
                            events.add(OcrTrackEvent(block.text, timestampMs, block.confidence))
                        } else
                            blocks.putIfAbsent(
                                block.text.normalizedForDeduplication(),
                                timestampMs to block.text,
                            )
                    }
                }

                when {
                    video -> processVideoFrames(file, ::processFrame)
                    meme.mimeType == "image/gif" -> processGifFrames(file, yolo, ::processFrame)
                    else -> processFrame(OcrImageLoader.load(file), null)
                }
                val output =
                    if (tracking != null) {
                        ChronologicalTrackAccumulator(tracking.windowMs, tracking.fuzzyThreshold)
                            .assemble(events)
                            .map { it.timestampMs to it.text }
                    } else blocks.values.toList()
                profile.textBlocks = output.size
                extractedTextChunkDao.deleteForMemeAndSource(
                    meme.id,
                    ExtractedTextSource.Ocr.storageValue,
                )
                if (output.isNotEmpty())
                    extractedTextChunkDao.insertAll(
                        output.map { (timestampMs, text) ->
                            ExtractedTextChunkEntity(
                                memeId = meme.id,
                                source = ExtractedTextSource.Ocr.storageValue,
                                timestampMs = timestampMs,
                                text = text,
                                modelReleaseTag = modelPackage.releaseTag,
                                createdAtMillis = System.currentTimeMillis(),
                            )
                        }
                    )
                return true
            } finally {
                engine.close()
            }
        } finally {
            profile.totalMs = android.os.SystemClock.elapsedRealtime() - startedAt
        }
    }

    private suspend fun processVideoFrames(file: File, process: suspend (OcrImage, Long?) -> Unit) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            val durationMs =
                retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()
                    ?.takeIf { it > 0 }
                    ?: findVideoDurationMs(context, Uri.fromFile(file))
                    ?: error("Cannot determine video duration")
            val width =
                retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toIntOrNull()
            val height =
                retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toIntOrNull()
            val rotation =
                retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                    ?.toIntOrNull()
            val rotated = rotation == 90 || rotation == 270
            val target =
                if (width != null && height != null && width > 0 && height > 0) {
                    scaledSize(if (rotated) height else width, if (rotated) width else height)
                } else null
            val fpsQuarters = settings.observeSettings().first().videoOcrFpsQuarters
            for (timestampMs in videoFrameTimestamps(durationMs, fpsQuarters)) {
                currentCoroutineContext().ensureActive()
                val timeUs = timestampMs * 1_000L
                val bitmap =
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 && target != null) {
                        (try {
                            retriever.getScaledFrameAtTime(
                                timeUs,
                                MediaMetadataRetriever.OPTION_CLOSEST,
                                target.first,
                                target.second,
                            )
                        } catch (_: RuntimeException) {
                            null
                        })
                            ?: retriever.getFrameAtTime(
                                timeUs,
                                MediaMetadataRetriever.OPTION_CLOSEST,
                            )
                    } else {
                        retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                    }) ?: error("Cannot decode video frame at ${timestampMs}ms")
                try {
                    processBitmap(bitmap, timestampMs, process)
                } finally {
                    bitmap.recycle()
                }
            }
        } finally {
            retriever.release()
        }
    }

    @Suppress(
        "DEPRECATION"
    ) // AnimatedImageDrawable cannot expose individual GIF frames by timestamp.
    private suspend fun processGifFrames(
        file: File,
        yolo: Boolean,
        process: suspend (OcrImage, Long?) -> Unit,
    ) {
        val movie = Movie.decodeFile(file.absolutePath) ?: error("Cannot decode GIF")
        require(movie.width() > 0 && movie.height() > 0) { "Invalid GIF size" }
        val durationMs = movie.duration().takeIf { it > 0 }?.toLong() ?: 1L
        val (width, height) = scaledSize(movie.width(), movie.height())
        val timestamps =
            if (yolo) {
                animatedFrameTimestamps(durationMs)
            } else {
                sequenceOf(0L, durationMs / 2, (durationMs - 1).coerceAtLeast(0)).distinct()
            }
        for (timestampMs in timestamps) {
            currentCoroutineContext().ensureActive()
            movie.setTime(timestampMs.toInt())
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(bitmap)
                canvas.scale(width.toFloat() / movie.width(), height.toFloat() / movie.height())
                movie.draw(canvas, 0f, 0f)
                process(OcrImageLoader.fromBitmap(bitmap), timestampMs)
            } finally {
                bitmap.recycle()
            }
        }
    }

    private suspend fun processBitmap(
        bitmap: Bitmap,
        timestampMs: Long,
        process: suspend (OcrImage, Long?) -> Unit,
    ) {
        val (width, height) = scaledSize(bitmap.width, bitmap.height)
        val scaled =
            if (bitmap.width != width || bitmap.height != height) {
                Bitmap.createScaledBitmap(bitmap, width, height, true)
            } else bitmap
        try {
            process(OcrImageLoader.fromBitmap(scaled), timestampMs)
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
    }

    private fun scaledSize(width: Int, height: Int): Pair<Int, Int> {
        val scale = minOf(1f, OcrImageLoader.MAX_IMAGE_SIDE.toFloat() / maxOf(width, height))
        return (width * scale).roundToInt().coerceAtLeast(1) to
            (height * scale).roundToInt().coerceAtLeast(1)
    }

    private fun String.normalizedForDeduplication(): String =
        lowercase().replace(Regex("\\s+"), " ").trim()
}

internal fun animatedFrameTimestamps(durationMs: Long, intervalMs: Long = 500L): Sequence<Long> {
    require(durationMs > 0)
    require(intervalMs > 0)
    return generateSequence(0L) { previous ->
        if (durationMs - previous > intervalMs) previous + intervalMs else null
    }
}

internal fun videoFrameTimestamps(durationMs: Long, fpsQuarters: Int): Sequence<Long> {
    require(durationMs > 0)
    require(fpsQuarters in 1..10)
    return generateSequence(0L) { it + 1 }
        .map { index -> index * 4_000L / fpsQuarters }
        .takeWhile { it < durationMs }
}

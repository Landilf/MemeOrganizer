package ru.landilf.memeorganizer.data.ml

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import java.nio.FloatBuffer
import java.security.MessageDigest
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.domain.model.ml.OcrDetectorStats
import ru.landilf.memeorganizer.domain.model.ml.OcrEngine
import ru.landilf.memeorganizer.domain.model.ml.OcrImage
import ru.landilf.memeorganizer.domain.model.ml.OcrProfile
import ru.landilf.memeorganizer.domain.model.ml.OcrTextBlock

/** YOLO text detection and PP-OCR recognition without OpenCV. */
internal class YoloOcrEngine
private constructor(
    private val environment: OrtEnvironment,
    private val detector: OrtSession,
    private val recognizer: OrtSession,
    private val dictionary: List<String>,
    private val profile: OcrProfile?,
    private val lineClustering: LineClustering?,
    private val confidenceThreshold: Float,
) : OcrEngine {
    private var previousFrameText = emptyMap<String, Pair<String, Float>>()

    override suspend fun recognize(image: OcrImage): List<OcrTextBlock> =
        withContext(Dispatchers.Default) {
            val source = Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888)
            try {
                val row = IntArray(image.width)
                repeat(image.height) { y ->
                    repeat(image.width) { x ->
                        val offset = (y * image.width + x) * 3
                        row[x] =
                            Color.rgb(
                                image.bgrPixels[offset + 2].toInt() and 0xff,
                                image.bgrPixels[offset + 1].toInt() and 0xff,
                                image.bgrPixels[offset].toInt() and 0xff,
                            )
                    }
                    source.setPixels(row, 0, image.width, 0, y, image.width, 1)
                }
                val currentFrameText = mutableMapOf<String, Pair<String, Float>>()
                val detected = detect(source)
                val boxes = lineClustering?.let { clusterTextLines(detected, it) } ?: detected
                val blocks =
                    boxes.mapNotNull { box ->
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        val crop = expandNarrowOcrBox(box, image.width, image.height)
                        val key = cropDigest(source, crop)
                        val cached = previousFrameText[key]
                        if (cached != null) profile?.let { it.recognizerCacheHits++ }
                        val recognition =
                            cached ?: recognizeBox(source, crop) ?: return@mapNotNull null
                        currentFrameText[key] = recognition
                        OcrTextBlock(
                            text = recognition.first,
                            left = box.left / image.width,
                            top = box.top / image.height,
                            right = box.right / image.width,
                            bottom = box.bottom / image.height,
                            confidence = recognition.second,
                        )
                    }
                previousFrameText = currentFrameText
                blocks
            } finally {
                source.recycle()
            }
        }

    private fun cropDigest(source: Bitmap, box: YoloTextBox): String {
        val left = floor(box.left).toInt().coerceIn(0, source.width - 1)
        val top = floor(box.top).toInt().coerceIn(0, source.height - 1)
        val right = ceil(box.right).toInt().coerceIn(left + 1, source.width)
        val bottom = ceil(box.bottom).toInt().coerceIn(top + 1, source.height)
        val width = right - left
        val height = bottom - top
        val digest = MessageDigest.getInstance("SHA-256")
        val row = IntArray(width)
        val bytes = ByteArray(width * 4)
        digest.update("$width:$height:".toByteArray(Charsets.US_ASCII))
        for (y in top until bottom) {
            source.getPixels(row, 0, width, left, y, width, 1)
            row.forEachIndexed { index, color ->
                val offset = index * 4
                bytes[offset] = (color ushr 24).toByte()
                bytes[offset + 1] = (color ushr 16).toByte()
                bytes[offset + 2] = (color ushr 8).toByte()
                bytes[offset + 3] = color.toByte()
            }
            digest.update(bytes)
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    private fun detect(source: Bitmap): List<YoloTextBox> {
        val inputBitmap = Bitmap.createBitmap(INPUT_SIZE, INPUT_SIZE, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)
        try {
            Canvas(inputBitmap).apply {
                drawBitmap(
                    source,
                    null,
                    Rect(0, 0, INPUT_SIZE, INPUT_SIZE),
                    Paint(Paint.FILTER_BITMAP_FLAG),
                )
            }
            inputBitmap.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
        } finally {
            inputBitmap.recycle()
        }
        val values = FloatArray(3 * pixels.size)
        pixels.forEachIndexed { index, pixel ->
            values[index] = Color.red(pixel) / 255f
            values[pixels.size + index] = Color.green(pixel) / 255f
            values[2 * pixels.size + index] = Color.blue(pixel) / 255f
        }
        val candidates =
            OnnxTensor.createTensor(
                    environment,
                    FloatBuffer.wrap(values),
                    longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong()),
                )
                .use { input ->
                    timedOcrModel(profile, detector = true) {
                            detector.run(mapOf("images" to input))
                        }
                        .use { output ->
                            @Suppress("UNCHECKED_CAST")
                            val channels = (output[0].value as Array<Array<FloatArray>>)[0]
                            require(
                                channels.size == 5 && channels.all { it.size == channels[0].size }
                            )
                            val stats =
                                profile?.let {
                                    it.detectorStats
                                        ?: OcrDetectorStats().also { value ->
                                            it.detectorStats = value
                                        }
                                }
                            channels[0].indices.mapNotNull { index ->
                                val score = channels[4][index]
                                stats?.recordScore(score, confidenceThreshold)
                                if (!score.isFinite() || score < confidenceThreshold || score > 1f)
                                    return@mapNotNull null
                                val x = channels[0][index]
                                val y = channels[1][index]
                                val w = channels[2][index]
                                val h = channels[3][index]
                                if (
                                    !x.isFinite() ||
                                        !y.isFinite() ||
                                        !w.isFinite() ||
                                        !h.isFinite() ||
                                        w <= 0f ||
                                        h <= 0f
                                )
                                    return@mapNotNull null
                                mapYoloBox(
                                    x,
                                    y,
                                    w,
                                    h,
                                    score,
                                    source.width,
                                    source.height,
                                    INPUT_SIZE,
                                )
                            }
                        }
                }
        val remaining = suppressOverlappingTextBoxes(candidates, NMS_THRESHOLD)
        profile?.detectorStats?.recordBoxes(candidates.size, remaining.map { it.score })
        return remaining.sortedWith(compareBy<YoloTextBox> { it.top }.thenBy { it.left })
    }

    private fun recognizeBox(source: Bitmap, box: YoloTextBox): Pair<String, Float>? {
        val left = floor(box.left).toInt().coerceIn(0, source.width - 1)
        val top = floor(box.top).toInt().coerceIn(0, source.height - 1)
        val right = ceil(box.right).toInt().coerceIn(left + 1, source.width)
        val bottom = ceil(box.bottom).toInt().coerceIn(top + 1, source.height)
        val width =
            ceil(RECOGNIZER_HEIGHT.toFloat() * (right - left) / (bottom - top))
                .toInt()
                .coerceIn(1, RECOGNIZER_WIDTH)
        val paddedWidth = ((width + 31) / 32 * 32).coerceAtMost(RECOGNIZER_WIDTH)
        val resized = Bitmap.createBitmap(width, RECOGNIZER_HEIGHT, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(width * RECOGNIZER_HEIGHT)
        try {
            Canvas(resized)
                .drawBitmap(
                    source,
                    Rect(left, top, right, bottom),
                    RectF(0f, 0f, width.toFloat(), RECOGNIZER_HEIGHT.toFloat()),
                    Paint(Paint.FILTER_BITMAP_FLAG),
                )
            resized.getPixels(pixels, 0, width, 0, 0, width, RECOGNIZER_HEIGHT)
        } finally {
            resized.recycle()
        }
        val plane = RECOGNIZER_HEIGHT * paddedWidth
        val values = FloatArray(3 * plane)
        pixels.forEachIndexed { index, pixel ->
            val target = index / width * paddedWidth + index % width
            values[target] = Color.blue(pixel) / 127.5f - 1f
            values[plane + target] = Color.green(pixel) / 127.5f - 1f
            values[2 * plane + target] = Color.red(pixel) / 127.5f - 1f
        }
        return OnnxTensor.createTensor(
                environment,
                FloatBuffer.wrap(values),
                longArrayOf(1, 3, RECOGNIZER_HEIGHT.toLong(), paddedWidth.toLong()),
            )
            .use { input ->
                timedOcrModel(profile, detector = false) { recognizer.run(mapOf("x" to input)) }
                    .use { output ->
                        @Suppress("UNCHECKED_CAST")
                        val logits = (output[0].value as Array<Array<FloatArray>>)[0]
                        var previous = -1
                        var confidenceSum = 0f
                        var confidenceCount = 0
                        val text =
                            buildString {
                                    logits.forEach { row ->
                                        val current =
                                            row.indices.maxByOrNull(row::get) ?: return@forEach
                                        if (current != 0 && current != previous)
                                            dictionary.getOrNull(current - 1)?.let {
                                                append(it)
                                                confidenceSum +=
                                                    row[current]
                                                        .takeIf { it.isFinite() }
                                                        ?.coerceIn(0f, 1f) ?: 0f
                                                confidenceCount++
                                            }
                                        previous = current
                                    }
                                }
                                .trim()
                        if (text.isBlank() || confidenceCount == 0) null
                        else text to (confidenceSum / confidenceCount)
                    }
            }
    }

    override fun close() {
        detector.close()
        recognizer.close()
    }

    companion object {
        private const val INPUT_SIZE = 640
        private const val RECOGNIZER_HEIGHT = 48
        private const val RECOGNIZER_WIDTH = 2048
        private const val LEGACY_CONFIDENCE_THRESHOLD = 0.3f
        private const val NMS_THRESHOLD = 0.45f

        fun open(
            det: ModelPackageComponent,
            rec: ModelPackageComponent,
            profile: OcrProfile?,
        ): YoloOcrEngine {
            val dictionaryFile = requireNotNull(rec.auxiliaryFiles["ocr/dict.txt"])
            val dictionary = dictionaryFile.readLines().filter(String::isNotBlank) + " "
            val environment = OrtEnvironment.getEnvironment()
            val detector = environment.createSession(det.modelFile.absolutePath)
            try {
                return YoloOcrEngine(
                    environment,
                    detector,
                    environment.createSession(rec.modelFile.absolutePath),
                    dictionary,
                    profile,
                    det.lineClustering,
                    det.confidenceThreshold ?: LEGACY_CONFIDENCE_THRESHOLD,
                )
            } catch (error: Throwable) {
                detector.close()
                throw error
            }
        }
    }
}

internal inline fun <T> timedOcrModel(profile: OcrProfile?, detector: Boolean, block: () -> T): T {
    val startedAt = android.os.SystemClock.elapsedRealtime()
    try {
        return block()
    } finally {
        if (profile != null) {
            val elapsed = android.os.SystemClock.elapsedRealtime() - startedAt
            if (detector) profile.detectorMs = (profile.detectorMs ?: 0) + elapsed
            else profile.recognizerMs = (profile.recognizerMs ?: 0) + elapsed
        }
    }
}

internal data class YoloTextBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val score: Float,
)

internal fun mapYoloBox(
    x: Float,
    y: Float,
    width: Float,
    height: Float,
    score: Float,
    imageWidth: Int,
    imageHeight: Int,
    inputSize: Int,
): YoloTextBox? {
    val scaleX = imageWidth.toFloat() / inputSize
    val scaleY = imageHeight.toFloat() / inputSize
    val box =
        YoloTextBox(
            ((x - width / 2) * scaleX).coerceIn(0f, imageWidth.toFloat()),
            ((y - height / 2) * scaleY).coerceIn(0f, imageHeight.toFloat()),
            ((x + width / 2) * scaleX).coerceIn(0f, imageWidth.toFloat()),
            ((y + height / 2) * scaleY).coerceIn(0f, imageHeight.toFloat()),
            score,
        )
    return box.takeIf { it.right - it.left > 3f && it.bottom - it.top > 3f }
}

/** Limits extra context to small, tall crops until the cutoff is validated against OCR samples. */
internal fun expandNarrowOcrBox(box: YoloTextBox, imageWidth: Int, imageHeight: Int): YoloTextBox {
    val width = box.right - box.left
    val height = box.bottom - box.top
    if (
        imageWidth <= 0 ||
            imageHeight <= 0 ||
            width <= 0f ||
            height < 1.5f * width ||
            height > imageHeight * 0.1f
    )
        return box
    val targetWidth = minOf(height, imageWidth.toFloat())
    val center = (box.left + box.right) / 2f
    val left = (center - targetWidth / 2f).coerceIn(0f, imageWidth - targetWidth)
    return box.copy(left = left, right = left + targetWidth)
}

internal fun clusterTextLines(boxes: List<YoloTextBox>, config: LineClustering): List<YoloTextBox> {
    val lines = mutableListOf<MutableList<YoloTextBox>>()
    boxes
        .sortedBy { (it.top + it.bottom) / 2f }
        .forEach { box ->
            val center = (box.top + box.bottom) / 2f
            val line =
                lines.firstOrNull { group ->
                    val top = group.minOf { it.top }
                    val bottom = group.maxOf { it.bottom }
                    val height =
                        minOf(
                            (box.bottom - box.top).coerceAtLeast(1f),
                            (bottom - top).coerceAtLeast(1f),
                        )
                    kotlin.math.abs(center - (top + bottom) / 2f) < height * config.yThresholdRatio
                }
            if (line == null) lines.add(mutableListOf(box)) else line.add(box)
        }
    return buildList {
        lines
            .sortedBy { group -> (group.minOf { it.top } + group.maxOf { it.bottom }) / 2f }
            .forEach { line ->
                val sorted = line.sortedBy { it.left }
                var current = sorted.first()
                var previous = current
                sorted.drop(1).forEach { next ->
                    val height =
                        maxOf(
                            (previous.bottom - previous.top).coerceAtLeast(1f),
                            (next.bottom - next.top).coerceAtLeast(1f),
                        )
                    if (next.left - previous.right < height * config.xGapMultiplier) {
                        current =
                            YoloTextBox(
                                minOf(current.left, next.left),
                                minOf(current.top, next.top),
                                maxOf(current.right, next.right),
                                maxOf(current.bottom, next.bottom),
                                maxOf(current.score, next.score),
                            )
                    } else {
                        add(current)
                        current = next
                    }
                    previous = next
                }
                add(current)
            }
    }
}

internal fun suppressOverlappingTextBoxes(
    boxes: List<YoloTextBox>,
    threshold: Float,
): List<YoloTextBox> {
    val selected = mutableListOf<YoloTextBox>()
    boxes
        .sortedByDescending { it.score }
        .take(300)
        .forEach { box ->
            val overlaps =
                selected.any { other ->
                    val intersection =
                        (minOf(box.right, other.right) - maxOf(box.left, other.left)).coerceAtLeast(
                            0f
                        ) *
                            (minOf(box.bottom, other.bottom) - maxOf(box.top, other.top))
                                .coerceAtLeast(0f)
                    val area = (box.right - box.left) * (box.bottom - box.top)
                    val otherArea = (other.right - other.left) * (other.bottom - other.top)
                    intersection / (area + otherArea - intersection) > threshold
                }
            if (!overlaps) selected += box
        }
    return selected
}

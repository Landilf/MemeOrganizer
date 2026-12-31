package ru.landilf.memeorganizer.data.ml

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

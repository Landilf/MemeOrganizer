package ru.landilf.memeorganizer.data.ml

import java.util.Locale
import kotlin.math.abs

data class OcrTrackEvent(val text: String, val timestampMs: Long, val confidence: Float)

/** Mirrors the model's chronological accumulation, retaining the first timestamp of each track. */
class ChronologicalTrackAccumulator(
    private val windowMs: Long = 1500,
    private val fuzzyThreshold: Double = 0.82,
) {
    fun assemble(events: List<OcrTrackEvent>): List<OcrTrackEvent> {
        val tracks = mutableListOf<OcrTrackEvent>()
        for (event in events.sortedBy { it.timestampMs }) {
            val text = normalize(event.text)
            if (text.isEmpty()) continue
            var matched = false
            for (index in tracks.indices.reversed()) {
                val previous = tracks[index]
                if (event.timestampMs - previous.timestampMs > windowMs) break
                val prior = normalize(previous.text)
                val winner =
                    when {
                        text == prior ->
                            if (event.confidence > previous.confidence) event.text
                            else previous.text
                        contains(prior, text) && !contains(text, prior) -> event.text
                        contains(text, prior) ->
                            if (
                                text.length == prior.length &&
                                    event.confidence > previous.confidence
                            )
                                event.text
                            else previous.text
                        text.length > 4 &&
                            prior.length > 4 &&
                            abs(text.length - prior.length) <= 2 &&
                            sequenceRatio(prior, text) >= fuzzyThreshold ->
                            if (
                                event.confidence > previous.confidence ||
                                    (event.confidence == previous.confidence &&
                                        text.length > prior.length)
                            )
                                event.text
                            else previous.text
                        else -> continue
                    }
                tracks[index] =
                    previous.copy(
                        text = winner,
                        confidence = maxOf(previous.confidence, event.confidence),
                    )
                matched = true
                break
            }
            if (!matched) tracks.add(event)
        }
        var last = ""
        return tracks.filter {
            normalize(it.text).let { normalized ->
                val keep = normalized.isNotEmpty() && normalized != last
                if (keep) last = normalized
                keep
            }
        }
    }

    private fun normalize(text: String) =
        text.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

    private fun contains(shorter: String, longer: String): Boolean =
        shorter.isNotEmpty() &&
            shorter.length <= longer.length &&
            (longer.contains(shorter) ||
                longer.split(' ').toSet().containsAll(shorter.split(' ').toSet()))
}

// SequenceMatcher's matching-block ratio (autojunk is irrelevant for normal short OCR lines).
private fun sequenceRatio(a: String, b: String): Double {
    fun matched(aStart: Int, aEnd: Int, bStart: Int, bEnd: Int): Int {
        var bestA = aStart
        var bestB = bStart
        var best = 0
        var previous = IntArray(bEnd - bStart + 1)
        for (i in aStart until aEnd) {
            val current = IntArray(previous.size)
            for (j in bStart until bEnd) {
                if (a[i] == b[j]) {
                    val length = previous[j - bStart] + 1
                    current[j - bStart + 1] = length
                    if (length > best) {
                        best = length
                        bestA = i - length + 1
                        bestB = j - length + 1
                    }
                }
            }
            previous = current
        }
        if (best == 0) return 0
        return best +
            matched(aStart, bestA, bStart, bestB) +
            matched(bestA + best, aEnd, bestB + best, bEnd)
    }
    return 2.0 * matched(0, a.length, 0, b.length) / (a.length + b.length)
}

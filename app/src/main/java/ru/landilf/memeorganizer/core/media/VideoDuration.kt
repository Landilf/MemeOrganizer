package ru.landilf.memeorganizer.core.media

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal suspend fun findVideoDurationMs(context: Context, uri: Uri): Long? =
    withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            val track =
                (0 until extractor.trackCount).firstOrNull { index ->
                    extractor
                        .getTrackFormat(index)
                        .getString(MediaFormat.KEY_MIME)
                        ?.startsWith("video/") == true
                } ?: return@withContext null
            val format = extractor.getTrackFormat(track)
            if (format.containsKey(MediaFormat.KEY_DURATION)) {
                val durationUs = format.getLong(MediaFormat.KEY_DURATION)
                if (durationUs > 0) return@withContext (durationUs - 1) / 1_000 + 1
            }
            // Fragmented files may omit duration metadata; inspect sample timestamps instead.
            extractor.selectTrack(track)
            var lastSampleUs = -1L
            while (extractor.sampleTime >= 0) {
                currentCoroutineContext().ensureActive()
                lastSampleUs = maxOf(lastSampleUs, extractor.sampleTime)
                if (!extractor.advance()) break
            }
            if (lastSampleUs >= 0) lastSampleUs / 1_000 + 1 else null
        } finally {
            extractor.release()
        }
    }

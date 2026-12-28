package ru.landilf.memeorganizer.core.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.os.Build
import java.io.File
import java.nio.ByteBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal fun playbackCopyFile(context: Context, source: File): File =
    File(context.cacheDir, "playback-video/${source.name}.mp4")

/** Makes a disposable playback copy only when the platform cannot read the source duration. */
internal suspend fun preparePlaybackCopy(context: Context, source: File) {
    val retriever = MediaMetadataRetriever()
    val rotation: Int?
    try {
        retriever.setDataSource(source.path)
        if (
            (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                ?: 0) > 0
        )
            return
        rotation =
            retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull()
    } finally {
        retriever.release()
    }
    val target = playbackCopyFile(context, source)
    if (!target.parentFile!!.let { it.isDirectory || it.mkdirs() }) return
    val temporary = File.createTempFile("video-", ".tmp", target.parentFile)
    val extractor = MediaExtractor()
    var muxer: MediaMuxer? = null
    var started = false
    try {
        extractor.setDataSource(source.path)
        val writer = MediaMuxer(temporary.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        muxer = writer
        if (rotation == 90 || rotation == 180 || rotation == 270)
            writer.setOrientationHint(rotation)
        val tracks = mutableMapOf<Int, Int>()
        var bufferSize = 1024 * 1024
        for (index in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(index)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return
            if (!mime.startsWith("video/") && !mime.startsWith("audio/")) return
            tracks[index] = writer.addTrack(format)
            extractor.selectTrack(index)
            if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                bufferSize = maxOf(bufferSize, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
            }
        }
        if (tracks.isEmpty()) return
        writer.start()
        started = true
        var buffer = ByteBuffer.allocateDirect(bufferSize)
        val info = MediaCodec.BufferInfo()
        var samples = 0
        val sampleCounts = IntArray(tracks.size)
        while (extractor.sampleTrackIndex >= 0) {
            currentCoroutineContext().ensureActive()
            if (Build.VERSION.SDK_INT >= 28) {
                val size = extractor.sampleSize
                require(size in 0..Int.MAX_VALUE.toLong())
                if (size > buffer.capacity()) buffer = ByteBuffer.allocateDirect(size.toInt())
            }
            buffer.clear()
            val size = extractor.readSampleData(buffer, 0)
            require(size >= 0 && size <= buffer.capacity())
            if (Build.VERSION.SDK_INT < 28) require(size < buffer.capacity())
            require(extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED == 0)
            val flags =
                if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0)
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                else 0
            info.set(0, size, extractor.sampleTime, flags)
            val outputTrack = requireNotNull(tracks[extractor.sampleTrackIndex])
            writer.writeSampleData(outputTrack, buffer, info)
            sampleCounts[outputTrack]++
            samples++
            if (!extractor.advance()) break
        }
        require(samples > 0)
        writer.stop()
        started = false
        writer.release()
        muxer = null
        val metadata = MediaMetadataRetriever()
        try {
            metadata.setDataSource(temporary.path)
            require(
                (metadata
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0) > 0
            )
        } finally {
            metadata.release()
        }
        val verification = MediaExtractor()
        try {
            verification.setDataSource(temporary.path)
            require(verification.trackCount == sampleCounts.size)
            repeat(verification.trackCount) { verification.selectTrack(it) }
            val verifiedCounts = IntArray(sampleCounts.size)
            while (verification.sampleTrackIndex >= 0) {
                currentCoroutineContext().ensureActive()
                verifiedCounts[verification.sampleTrackIndex]++
                if (!verification.advance()) break
            }
            require(sampleCounts.contentEquals(verifiedCounts))
        } finally {
            verification.release()
        }
        currentCoroutineContext().ensureActive()
        check(temporary.renameTo(target))
    } catch (e: CancellationException) {
        throw e
    } finally {
        if (started) runCatching { muxer?.stop() }
        muxer?.release()
        extractor.release()
        temporary.delete()
    }
}

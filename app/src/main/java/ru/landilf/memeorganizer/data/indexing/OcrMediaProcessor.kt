package ru.landilf.memeorganizer.data.indexing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Movie
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import ru.landilf.memeorganizer.data.ml.OcrImageLoader
import ru.landilf.memeorganizer.data.ml.OnnxOcrEngine
import ru.landilf.memeorganizer.data.ml.TextModelPackage
import ru.landilf.memeorganizer.data.storage.dao.ExtractedTextChunkDao
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeEntity
import ru.landilf.memeorganizer.data.storage.entities.search.ExtractedTextChunkEntity
import ru.landilf.memeorganizer.domain.model.ml.ExtractedTextSource
import ru.landilf.memeorganizer.domain.model.ml.OcrProfile

@Singleton
class OcrMediaProcessor @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val extractedTextChunkDao: ExtractedTextChunkDao
) {
    suspend fun process(meme: MemeEntity, modelPackage: TextModelPackage, profile: OcrProfile): Boolean {
        if (meme.mimeType.startsWith("video/")) {
            extractedTextChunkDao.deleteForMemeAndSource(meme.id, ExtractedTextSource.Ocr.storageValue)
            return false
        }
        val startedAt = android.os.SystemClock.elapsedRealtime()
        try {
            val file = File(context.filesDir, "memes/${meme.storedFileName}")
            val inputs: List<Pair<ru.landilf.memeorganizer.domain.model.ml.OcrImage, Long?>> = when {
                meme.mimeType.startsWith("image/") && meme.mimeType != "image/gif" -> {
                    listOf(OcrImageLoader.load(file) to null)
                }

                meme.mimeType == "image/gif" -> loadGifFrames(file)
                else -> null
            } ?: return false
            profile.frames = inputs.size
            val openStartedAt = android.os.SystemClock.elapsedRealtime()
            val engine = try {
                OnnxOcrEngine.open(modelPackage, profile)
            } finally {
                profile.modelOpenMs = android.os.SystemClock.elapsedRealtime() - openStartedAt
            } ?: return false
            try {
                val blocks = inputs.flatMap { (image, timestampMs) ->
                    engine.recognize(image).map { block -> timestampMs to block.text }
                }.distinctBy { (_, text) -> text.normalizedForDeduplication() }
                profile.textBlocks = blocks.size
                extractedTextChunkDao.deleteForMemeAndSource(meme.id, ExtractedTextSource.Ocr.storageValue)
                if (blocks.isNotEmpty()) extractedTextChunkDao.insertAll(
                    blocks.map { (timestampMs, text) ->
                        ExtractedTextChunkEntity(
                            memeId = meme.id,
                            source = ExtractedTextSource.Ocr.storageValue,
                            timestampMs = timestampMs,
                            text = text,
                            modelReleaseTag = modelPackage.releaseTag,
                            createdAtMillis = System.currentTimeMillis()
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

    @Suppress("DEPRECATION") // AnimatedImageDrawable cannot expose individual GIF frames by timestamp.
    private fun loadGifFrames(file: File): List<Pair<ru.landilf.memeorganizer.domain.model.ml.OcrImage, Long?>>? = runCatching {
        val movie = Movie.decodeFile(file.absolutePath) ?: return@runCatching null
        val durationMs = movie.duration().takeIf { it > 0 } ?: 1
        val scale = minOf(1f, OcrImageLoader.MAX_IMAGE_SIDE.toFloat() / maxOf(movie.width(), movie.height()))
        frameTimestamps(durationMs.toLong()).map { timestampMs ->
            movie.setTime(timestampMs.toInt())
            val bitmap = Bitmap.createBitmap(
                (movie.width() * scale).toInt().coerceAtLeast(1),
                (movie.height() * scale).toInt().coerceAtLeast(1),
                Bitmap.Config.ARGB_8888
            )
            val canvas = Canvas(bitmap)
            canvas.scale(scale, scale)
            movie.draw(canvas, 0f, 0f)
            try { OcrImageLoader.fromBitmap(bitmap) to timestampMs } finally { bitmap.recycle() }
        }
    }.getOrNull()

    private fun frameTimestamps(durationMs: Long): List<Long> = listOf(0L, durationMs / 2, (durationMs - 1).coerceAtLeast(0L)).distinct()

    private fun String.normalizedForDeduplication(): String = lowercase().replace(Regex("\\s+"), " ").trim()

}

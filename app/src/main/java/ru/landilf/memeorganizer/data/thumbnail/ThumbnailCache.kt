package ru.landilf.memeorganizer.data.thumbnail

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.data.storage.dao.MemeDao
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeEntity

@Singleton
class ThumbnailCache
@Inject
constructor(@param:ApplicationContext private val context: Context, private val memeDao: MemeDao) {
    suspend fun generateMissing() =
        withContext(Dispatchers.IO) {
            for (meme in memeDao.getAll()) {
                ensure(meme)
            }
        }

    suspend fun ensure(meme: MemeEntity): Boolean =
        withContext(Dispatchers.IO) {
            val target = thumbnailFile(meme.storedFileName)
            val source = File(context.filesDir, "memes/${meme.storedFileName}")
            lock(target).withLock {
                (target.isFile && target.length() > 0) ||
                    generate(source, target, meme.mimeType.startsWith("video/"))
            }
        }

    suspend fun delete(storedFileName: String) =
        withContext(Dispatchers.IO) {
            val file = thumbnailFile(storedFileName)
            lock(file).withLock { file.delete() }
        }

    internal suspend fun clearFile(file: File) {
        lock(file).withLock {
            check(file.parentFile == File(context.filesDir, "thumbnails"))
            check(file.extension == "webp")
            check(file.delete() || !file.exists())
        }
    }

    private fun thumbnailFile(storedFileName: String) =
        File(context.filesDir, "thumbnails/$storedFileName.webp")

    internal companion object {
        private const val THUMBNAIL_SIZE_PX = 384
        private val locks = Array(64) { Mutex() }

        private fun lock(file: File) = locks[file.name.hashCode() and (locks.size - 1)]

        // Visible items bypass the background scan, sharing the same writer lock.
        suspend fun loadVisible(source: File, target: File, video: Boolean): Bitmap? =
            withContext(Dispatchers.IO) {
                lock(target).withLock {
                    if (target.isFile)
                        BitmapFactory.decodeFile(target.path)?.let {
                            return@withLock it
                        }
                    if (generate(source, target, video)) BitmapFactory.decodeFile(target.path)
                    else null
                }
            }

        private fun generate(source: File, target: File, video: Boolean): Boolean {
            if (!source.isFile) return false
            val bitmap =
                runCatching {
                        if (video) {
                            extractVideoFrame(source)
                        } else {
                            decodeImage(source)
                        }
                    }
                    .getOrNull() ?: return false

            target.parentFile?.mkdirs()
            val temporary = File(target.parentFile, ".${target.name}.tmp")
            return try {
                temporary.outputStream().use { output ->
                    val format =
                        if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSLESS
                        else {
                            @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
                        }
                    if (!bitmap.compress(format, 100, output)) return false
                }
                temporary.renameTo(target)
            } finally {
                temporary.delete()
                bitmap.recycle()
            }
        }

        private fun extractVideoFrame(source: File): Bitmap? {
            val retriever = MediaMetadataRetriever()
            return try {
                retriever.setDataSource(source.absolutePath)
                if (Build.VERSION.SDK_INT >= 27) {
                    retriever.getScaledFrameAtTime(
                        0,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        THUMBNAIL_SIZE_PX,
                        THUMBNAIL_SIZE_PX,
                    )
                } else {
                    retriever.getFrameAtTime(0)
                }
            } finally {
                retriever.release()
            }
        }

        private fun decodeImage(source: File): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(source.path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (
                bounds.outWidth / sample > THUMBNAIL_SIZE_PX ||
                    bounds.outHeight / sample > THUMBNAIL_SIZE_PX
            ) {
                sample *= 2
            }
            return BitmapFactory.decodeFile(
                source.path,
                BitmapFactory.Options().apply { inSampleSize = sample },
            )
        }
    }
}

package ru.landilf.memeorganizer.presentation.common

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.data.thumbnail.ThumbnailCache

private const val THUMBNAIL_SIZE_PX = 512

private val thumbnails =
    object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
private val thumbnailDecodeSemaphore = Semaphore(permits = 2)
private val videoDurations = LruCache<String, Long>(1024)
private val videoMetadataSemaphore = Semaphore(permits = 2)

private suspend fun loadVideoDuration(context: android.content.Context, uri: Uri): Long? =
    withContext(Dispatchers.IO) {
        val key = uri.toString()
        videoDurations.get(key)
            ?: videoMetadataSemaphore.withPermit {
                videoDurations.get(key)
                    ?: runCatching {
                            val retriever = MediaMetadataRetriever()
                            try {
                                retriever.setDataSource(context, uri)
                                retriever
                                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                                    ?.toLongOrNull()
                                    ?.takeIf { it > 0 }
                            } finally {
                                retriever.release()
                            }
                        }
                        .getOrNull()
                        ?.also { videoDurations.put(key, it) }
            }
    }

private fun formatVideoDuration(durationMillis: Long): String {
    val seconds = durationMillis / 1000
    return if (seconds >= 3600) {
        String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
    } else {
        String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
    }
}

private fun thumbnailKey(uri: Uri, video: Boolean) = if (video) "video:${uri}" else "image:${uri}"

private fun generatedThumbnailFile(uri: Uri): File? {
    if (uri.scheme != "file") return null
    val source = uri.path?.let(::File) ?: return null
    val mediaDirectory = source.parentFile?.takeIf { it.name == "memes" } ?: return null
    val filesDirectory = mediaDirectory.parentFile ?: return null
    return File(filesDirectory, "thumbnails/${source.name}.webp")
}

private suspend fun loadThumbnail(key: String, decode: () -> Bitmap?): Bitmap? =
    withContext(Dispatchers.IO) {
        thumbnails.get(key)
            ?: thumbnailDecodeSemaphore.withPermit {
                thumbnails.get(key)
                    ?: runCatching(decode).getOrNull()?.also { thumbnails.put(key, it) }
            }
    }

internal suspend fun loadVideoFrame(context: android.content.Context, uri: Uri): Bitmap? {
    val key = thumbnailKey(uri, video = true)
    return loadThumbnail(key) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            if (Build.VERSION.SDK_INT >= 27)
                retriever.getScaledFrameAtTime(
                    0,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    THUMBNAIL_SIZE_PX,
                    THUMBNAIL_SIZE_PX,
                )
            else retriever.getFrameAtTime(0)
        } finally {
            retriever.release()
        }
    }
}

private suspend fun loadImageThumbnail(context: android.content.Context, uri: Uri): Bitmap? {
    val key = thumbnailKey(uri, video = false)
    return loadThumbnail(key) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            null
        } else {
            var sample = 1
            while (
                bounds.outWidth / sample > THUMBNAIL_SIZE_PX ||
                    bounds.outHeight / sample > THUMBNAIL_SIZE_PX
            ) {
                sample *= 2
            }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(
                    it,
                    null,
                    BitmapFactory.Options().apply { inSampleSize = sample },
                )
            }
        }
    }
}

@Composable
fun MediaThumbnail(uri: Uri, mimeType: String?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val video = mimeType?.startsWith("video/") == true
    val key = remember(uri, video) { thumbnailKey(uri, video) }
    val generatedFile = remember(uri) { generatedThumbnailFile(uri) }
    val generatedKey = generatedFile?.let { "thumbnail:${it.path}" }
    val duration by
        produceState<Long?>(
            initialValue = if (video) videoDurations.get(uri.toString()) else null,
            key1 = uri,
            key2 = video,
        ) {
            value = if (video) loadVideoDuration(context, uri) else null
        }
    val bitmap by
        produceState<Bitmap?>(
            initialValue = generatedKey?.let(thumbnails::get) ?: thumbnails.get(key),
            key1 = key,
            key2 = generatedKey,
        ) {
            value = generatedKey?.let(thumbnails::get) ?: thumbnails.get(key)
            if (value != null) return@produceState
            if (generatedFile != null && generatedKey != null) {
                val source = File(requireNotNull(uri.path))
                value = thumbnailDecodeSemaphore.withPermit {
                    thumbnails.get(generatedKey)
                        ?: try {
                            withContext(Dispatchers.IO) {
                                if (source.parentFile != File(context.filesDir, "memes")) {
                                    return@withContext null
                                }
                                ThumbnailCache.loadVisible(source, generatedFile, video)
                                    ?.also { thumbnails.put(generatedKey, it) }
                            }
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            null
                        }
                }
                if (value != null) return@produceState
            }
            value =
                thumbnails.get(key)
                    ?: if (video) {
                        loadVideoFrame(context, uri)
                    } else {
                        loadImageThumbnail(context, uri)
                    }
        }
    Box(
        modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val image = bitmap
        if (image != null)
            Image(
                image.asImageBitmap(),
                null,
                Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        else if (generatedFile == null)
            Icon(
                Icons.Default.BrokenImage,
                contentDescription = stringResource(R.string.media_preview_unavailable),
            )
        if (video)
            Icon(
                Icons.Default.PlayCircle,
                contentDescription = stringResource(R.string.media_video_description),
                tint = androidx.compose.ui.graphics.Color.White,
            )
        if (video && duration != null) {
            Text(
                text = formatVideoDuration(requireNotNull(duration)),
                modifier =
                    Modifier.align(Alignment.BottomStart)
                        .padding(4.dp)
                        .background(
                            MaterialTheme.colorScheme.scrim.copy(alpha = 0.7f),
                            MaterialTheme.shapes.extraSmall,
                        )
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

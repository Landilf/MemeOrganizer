package ru.landilf.memeorganizer.presentation.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.util.LruCache
import android.util.Size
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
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
private val thumbnailSlots = ThumbnailSlots()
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

private suspend fun loadThumbnail(
    key: String,
    prefetch: Boolean = false,
    decode: suspend () -> Bitmap?,
): Bitmap? =
    withContext(Dispatchers.IO) {
        thumbnails.get(key)
            ?: thumbnailSlots.decode(prefetch) {
                thumbnails.get(key)
                    ?: try {
                        decode()?.also { thumbnails.put(key, it) }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        null
                    }
            }
    }

internal suspend fun loadVideoFrame(context: Context, uri: Uri): Bitmap? =
    loadThumbnail(thumbnailKey(uri, video = true)) {
        decodeVideoFrame(context, uri, THUMBNAIL_SIZE_PX)
    }

private fun decodeVideoFrame(context: Context, uri: Uri, size: Int): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, uri)
        if (Build.VERSION.SDK_INT >= 27)
            retriever.getScaledFrameAtTime(
                0,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                size,
                size,
            )
        else retriever.getFrameAtTime(0)
    } finally {
        retriever.release()
    }
}

private fun decodeImage(context: Context, uri: Uri, size: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, bounds)
    }
    return if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        null
    } else {
        var sample = 1
        while (bounds.outWidth / sample > size || bounds.outHeight / sample > size) {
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

private suspend fun systemThumbnail(context: Context, uri: Uri, size: Int): Bitmap? {
    if (Build.VERSION.SDK_INT < 29) return null
    return suspendCancellableCoroutine { continuation ->
        val signal = CancellationSignal()
        continuation.invokeOnCancellation { signal.cancel() }
        try {
            val result = context.contentResolver.loadThumbnail(uri, Size(size, size), signal)
            continuation.resumeWith(Result.success(result))
        } catch (error: Exception) {
            continuation.resumeWithException(error)
        }
    }
}

@Composable
internal fun PickerThumbnail(
    uri: Uri,
    mimeType: String,
    size: Int,
    prefetch: Boolean,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val video = mimeType.startsWith("video/")
    val cacheKey = remember(uri, video, size) { "picker:$size:${thumbnailKey(uri, video)}" }
    key(cacheKey) {
        var failed by remember { mutableStateOf(false) }
        val bitmap by
            produceState<Bitmap?>(thumbnails.get(cacheKey), prefetch) {
                if (value != null) return@produceState
                failed = false
                value =
                    loadThumbnail(cacheKey, prefetch) {
                        loadPickerPreview(
                            system = { systemThumbnail(context, uri, size) },
                            fallback = {
                                if (video) decodeVideoFrame(context, uri, size)
                                else decodeImage(context, uri, size)
                            },
                        )
                    }
                failed = value == null
            }
        val duration by
            produceState<Long?>(null, prefetch) {
                if (video && !prefetch) value = loadVideoDuration(context, uri)
            }
        ThumbnailContent(bitmap, video, duration, failed, modifier)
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
                value =
                    thumbnailSlots.decode {
                        thumbnails.get(generatedKey)
                            ?: try {
                                withContext(Dispatchers.IO) {
                                    if (source.parentFile != File(context.filesDir, "memes")) {
                                        return@withContext null
                                    }
                                    ThumbnailCache.loadVisible(source, generatedFile, video)?.also {
                                        thumbnails.put(generatedKey, it)
                                    }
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
                        loadThumbnail(key) { decodeImage(context, uri, THUMBNAIL_SIZE_PX) }
                    }
        }
    ThumbnailContent(bitmap, video, duration, generatedFile == null, modifier)
}

@Composable
private fun ThumbnailContent(
    image: Bitmap?,
    video: Boolean,
    duration: Long?,
    showBrokenImage: Boolean,
    modifier: Modifier,
) {
    Box(
        modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null)
            Image(
                image.asImageBitmap(),
                null,
                Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        else if (showBrokenImage)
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
                text = formatVideoDuration(duration),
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

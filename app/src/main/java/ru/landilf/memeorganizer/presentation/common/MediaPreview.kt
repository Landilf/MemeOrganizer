package ru.landilf.memeorganizer.presentation.common

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.widget.ImageView
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.core.media.playbackCopyFile
import ru.landilf.memeorganizer.core.media.preparePlaybackCopy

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

private suspend fun loadVideoFrame(context: android.content.Context, uri: Uri): Bitmap? {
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

private suspend fun loadOriginalImage(context: android.content.Context, uri: Uri): Bitmap? =
    withContext(Dispatchers.IO) {
        runCatching {
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            }
            .getOrNull()
    }

private suspend fun loadGeneratedThumbnail(file: File): Bitmap? =
    loadThumbnail("thumbnail:${file.path}") { BitmapFactory.decodeFile(file.path) }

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
            if (generatedFile != null) {
                repeat(50) {
                    if (generatedFile.isFile) {
                        value = loadGeneratedThumbnail(generatedFile)
                        return@produceState
                    }
                    delay(100)
                }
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
                        .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

@Composable
fun FullMedia(
    uri: Uri,
    mimeType: String?,
    modifier: Modifier = Modifier,
    active: Boolean = true,
    controlsVisible: Boolean = true,
    interactionVersion: Long = 0,
    autoHideEnabled: Boolean = true,
    onToggleControls: () -> Unit = {},
) {
    if (mimeType?.startsWith("video/") == true) {
        VideoPreview(
            uri,
            mimeType,
            modifier,
            active,
            controlsVisible,
            interactionVersion,
            autoHideEnabled,
            onToggleControls,
        )
    } else if (Build.VERSION.SDK_INT >= 28) {
        val context = LocalContext.current
        val drawable by
            produceState<android.graphics.drawable.Drawable?>(null, uri) {
                value =
                    withContext(Dispatchers.IO) {
                        runCatching {
                                ImageDecoder.decodeDrawable(
                                    ImageDecoder.createSource(context.contentResolver, uri)
                                )
                            }
                            .getOrNull()
                    }
            }
        ZoomableMedia(
            uri,
            modifier.pointerInput(uri) { detectTapGestures(onTap = { onToggleControls() }) },
        ) { transform ->
            AndroidView(
                modifier = Modifier.fillMaxSize().then(transform),
                factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
                update = {
                    it.setImageDrawable(drawable)
                    (drawable as? AnimatedImageDrawable)?.start()
                },
                onRelease = { (it.drawable as? AnimatedImageDrawable)?.stop() },
            )
        }
    } else {
        val context = LocalContext.current
        val bitmap by
            produceState<Bitmap?>(initialValue = null, uri) {
                value = loadOriginalImage(context, uri)
            }
        ZoomableMedia(
            uri,
            modifier.pointerInput(uri) { detectTapGestures(onTap = { onToggleControls() }) },
        ) { transform ->
            bitmap?.let {
                Image(
                    bitmap = it.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().then(transform),
                    contentScale = ContentScale.Fit,
                )
            }
        }
    }
}

@Composable
private fun ZoomableMedia(uri: Uri, modifier: Modifier, content: @Composable (Modifier) -> Unit) {
    var scale by remember(uri) { mutableStateOf(1f) }
    var offset by remember(uri) { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val transformState = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 5f)
        val maxX = size.width * (scale - 1f) / 2f
        val maxY = size.height * (scale - 1f) / 2f
        offset =
            Offset(
                (offset.x + pan.x).coerceIn(-maxX, maxX),
                (offset.y + pan.y).coerceIn(-maxY, maxY),
            )
    }
    Box(
        modifier
            .onSizeChanged { size = it }
            .transformable(state = transformState, canPan = { scale > 1f }),
        contentAlignment = Alignment.Center,
    ) {
        content(
            Modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
                clip = true
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VideoPreview(
    uri: Uri,
    mimeType: String,
    modifier: Modifier,
    active: Boolean,
    controlsVisible: Boolean,
    interactionVersion: Long,
    autoHideEnabled: Boolean,
    onToggleControls: () -> Unit,
) {
    val context = LocalContext.current
    val sourceFile =
        remember(uri) {
            uri.path?.let(::File)?.takeIf {
                uri.scheme == "file" && it.parentFile == File(context.filesDir, "memes")
            }
        }
    var playbackUri by remember(uri) { mutableStateOf(uri) }
    var preparingPlayback by
        remember(uri) { mutableStateOf(sourceFile != null && mimeType.equals("video/mp4", true)) }
    var started by remember(uri) { mutableStateOf(false) }
    var playing by remember(uri) { mutableStateOf(false) }
    var position by remember(uri) { mutableStateOf(0) }
    var duration by remember(uri) { mutableStateOf(0) }
    var playerView by remember(uri) { mutableStateOf<VideoView?>(null) }
    var mediaPlayer by remember(uri) { mutableStateOf<MediaPlayer?>(null) }
    var scrubbing by remember(uri) { mutableStateOf(false) }
    var seekInFlight by remember(uri) { mutableStateOf(false) }
    var seekAvailable by remember(uri) { mutableStateOf(true) }
    var queuedSeek by remember(uri) { mutableStateOf<Int?>(null) }
    var lastInteraction by remember(uri) { mutableStateOf(0L) }
    val sliderInteractions = remember(uri) { MutableInteractionSource() }
    val sliderPressed by sliderInteractions.collectIsPressedAsState()
    val sliderDragged by sliderInteractions.collectIsDraggedAsState()
    val currentControlsVisible by rememberUpdatedState(controlsVisible)
    val currentToggleControls by rememberUpdatedState(onToggleControls)
    val frame by produceState<Bitmap?>(null, uri) { value = loadVideoFrame(context, uri) }

    LaunchedEffect(uri, sourceFile, mimeType) {
        if (sourceFile != null && mimeType.equals("video/mp4", true)) {
            val copy = playbackCopyFile(context, sourceFile)
            try {
                withContext(Dispatchers.IO) {
                    if (!copy.isFile) preparePlaybackCopy(context, sourceFile)
                }
                if (copy.isFile) playbackUri = Uri.fromFile(copy)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("VideoPreview", "Could not prepare video for seeking", e)
            } finally {
                preparingPlayback = false
            }
        }
    }

    fun seekTo(target: Int) {
        val player = mediaPlayer ?: return
        if (!seekAvailable) return
        position = target.coerceIn(0, duration)
        if (seekInFlight) {
            queuedSeek = position
        } else {
            seekInFlight = true
            try {
                player.seekTo(position.toLong(), MediaPlayer.SEEK_CLOSEST)
            } catch (_: IllegalStateException) {
                seekInFlight = false
                queuedSeek = null
                seekAvailable = false
            }
        }
    }

    LaunchedEffect(uri, active) {
        if (!active) {
            started = false
            playing = false
            scrubbing = false
            seekInFlight = false
            queuedSeek = null
            seekAvailable = true
            position = 0
            duration = 0
        }
    }
    LaunchedEffect(started, playing) {
        while (started && playing) {
            if (!scrubbing && !seekInFlight) {
                playerView?.let { position = it.currentPosition }
            }
            delay(250)
        }
    }
    LaunchedEffect(
        uri,
        active,
        started,
        playing,
        controlsVisible,
        scrubbing,
        sliderPressed,
        sliderDragged,
        lastInteraction,
        interactionVersion,
        autoHideEnabled,
    ) {
        if (
            active &&
                started &&
                playing &&
                controlsVisible &&
                autoHideEnabled &&
                !scrubbing &&
                !sliderPressed &&
                !sliderDragged
        ) {
            delay(2_000)
            onToggleControls()
        }
    }
    Box(
        modifier.background(androidx.compose.ui.graphics.Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        ZoomableMedia(
            uri,
            Modifier.fillMaxSize().pointerInput(uri, started, active, duration) {
                detectTapGestures(
                    onTap = {
                        lastInteraction++
                        if (!started && active) started = true else onToggleControls()
                    },
                    onDoubleTap = { point ->
                        if (started && active && duration > 0 && seekAvailable) {
                            lastInteraction++
                            val current =
                                if (seekInFlight || scrubbing) position
                                else playerView?.currentPosition ?: position
                            val target =
                                (current + if (point.x < size.width / 2f) -5000 else 5000).coerceIn(
                                    0,
                                    duration,
                                )
                            seekTo(target)
                        }
                    },
                )
            },
        ) { transform ->
            if (started && active && !preparingPlayback) {
                AndroidView(
                    modifier = Modifier.fillMaxSize().then(transform),
                    factory = {
                        VideoView(it).apply {
                            playerView = this
                            setOnPreparedListener { preparedPlayer ->
                                mediaPlayer = preparedPlayer
                                seekAvailable = true
                                duration = preparedPlayer.duration.coerceAtLeast(0)
                                preparedPlayer.setOnSeekCompleteListener {
                                    if (playerView === this) {
                                        val next = queuedSeek
                                        queuedSeek = null
                                        seekInFlight = false
                                        if (next != null) seekTo(next)
                                    }
                                }
                                start()
                                playing = true
                            }
                            setOnCompletionListener {
                                if (playerView === this) {
                                    playing = false
                                    if (!scrubbing && !seekInFlight) position = duration
                                    if (!currentControlsVisible) currentToggleControls()
                                }
                            }
                            setVideoURI(playbackUri)
                        }
                    },
                    onRelease = {
                        it.stopPlayback()
                        if (playerView === it) {
                            playerView = null
                            mediaPlayer = null
                            seekInFlight = false
                            queuedSeek = null
                            scrubbing = false
                        }
                    },
                )
            } else {
                frame?.let {
                    Image(
                        it.asImageBitmap(),
                        null,
                        Modifier.fillMaxSize().then(transform),
                        contentScale = ContentScale.Fit,
                    )
                }
            }
        }
        if ((controlsVisible || !started) && active) {
            IconButton(
                onClick = {
                    lastInteraction++
                    if (!started) started = true
                    else
                        playerView?.let {
                            if (it.isPlaying) {
                                it.pause()
                                playing = false
                            } else {
                                it.start()
                                playing = true
                            }
                        }
                },
                modifier = Modifier.align(Alignment.Center),
            ) {
                Icon(
                    if (playing) Icons.Default.Pause else Icons.Default.PlayCircle,
                    if (playing) stringResource(R.string.video_pause)
                    else stringResource(R.string.video_play),
                    tint = androidx.compose.ui.graphics.Color.White,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        if (started && active && controlsVisible) {
            val sliderColors =
                SliderDefaults.colors(
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = MaterialTheme.colorScheme.inversePrimary,
                    disabledActiveTrackColor = MaterialTheme.colorScheme.primary,
                    disabledInactiveTrackColor = MaterialTheme.colorScheme.inversePrimary,
                )
            Row(
                Modifier.align(Alignment.BottomCenter)
                    .padding(bottom = 80.dp)
                    .fillMaxWidth()
                    .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Slider(
                    value =
                        if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                    onValueChange = {
                        lastInteraction++
                        scrubbing = true
                        position = (it * duration).toInt()
                    },
                    onValueChangeFinished = {
                        lastInteraction++
                        scrubbing = false
                        seekTo(position)
                    },
                    modifier = Modifier.weight(1f),
                    enabled = duration > 0 && seekAvailable,
                    interactionSource = sliderInteractions,
                    thumb = {
                        Box(
                            Modifier.size(20.dp)
                                .background(MaterialTheme.colorScheme.primary, CircleShape)
                        )
                    },
                    track = { sliderState ->
                        SliderDefaults.Track(
                            sliderState = sliderState,
                            modifier = Modifier.height(10.dp),
                            enabled = duration > 0 && seekAvailable,
                            colors = sliderColors,
                            thumbTrackGapSize = 0.dp,
                        )
                    },
                )
                Text(
                    stringResource(R.string.video_position, position / 60000, position / 1000 % 60),
                    color = androidx.compose.ui.graphics.Color.White,
                )
            }
        }
    }
}

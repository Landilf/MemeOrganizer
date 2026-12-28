package ru.landilf.memeorganizer.presentation.common

import android.graphics.Bitmap
import android.media.MediaPlayer
import android.net.Uri
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.core.media.playbackCopyFile
import ru.landilf.memeorganizer.core.media.preparePlaybackCopy

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VideoPreview(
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
    var position by remember(uri) { mutableIntStateOf(0) }
    var duration by remember(uri) { mutableIntStateOf(0) }
    var playerView by remember(uri) { mutableStateOf<VideoView?>(null) }
    var mediaPlayer by remember(uri) { mutableStateOf<MediaPlayer?>(null) }
    var scrubbing by remember(uri) { mutableStateOf(false) }
    var seekInFlight by remember(uri) { mutableStateOf(false) }
    var seekAvailable by remember(uri) { mutableStateOf(true) }
    var queuedSeek by remember(uri) { mutableStateOf<Int?>(null) }
    var lastInteraction by remember(uri) { mutableLongStateOf(0L) }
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
                val progress = rememberSliderState()
                progress.value =
                    if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
                Slider(
                    state = progress,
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

package ru.landilf.memeorganizer.presentation.common

import android.graphics.Bitmap
import android.media.MediaPlayer
import android.net.Uri
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
    bottomBarHeight: Dp,
    onDismiss: () -> Unit,
    onToggleControls: () -> Unit,
) {
    val closing = LocalViewerClosing.current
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
            delay(250.milliseconds)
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
            delay(2_500.milliseconds)
            currentToggleControls()
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        ZoomableMedia(
            uri,
            Modifier.fillMaxSize()
                .pointerInput(uri, active, closing, started, duration, seekAvailable) {
                    if (!active || closing) return@pointerInput
                    val canSeek = started && duration > 0 && seekAvailable
                    val taps =
                        VideoTaps(
                            viewConfiguration.doubleTapMinTimeMillis,
                            viewConfiguration.doubleTapTimeoutMillis,
                        )
                    coroutineScope {
                        var pendingHide: Job? = null
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            pendingHide?.cancel()
                            if (down.isConsumed) {
                                taps.cancel()
                                return@awaitEachGesture
                            }
                            down.consume()
                            val up = waitForUpOrCancellation()
                            if (up == null) {
                                taps.cancel()
                                return@awaitEachGesture
                            }
                            up.consume()
                            lastInteraction++
                            if (!canSeek) {
                                currentToggleControls()
                                return@awaitEachGesture
                            }

                            val forward = up.position.x >= size.width / 2f
                            val seek = taps.isDoubleTap(down.uptimeMillis, up.uptimeMillis, forward)
                            if (!currentControlsVisible) {
                                currentToggleControls()
                            } else if (!seek) {
                                // A second press cancels hiding before the seek gesture completes.
                                pendingHide = launch {
                                    delay(viewConfiguration.doubleTapTimeoutMillis.milliseconds)
                                    if (currentControlsVisible) currentToggleControls()
                                }
                            }
                            if (seek) {
                                val current =
                                    if (seekInFlight || scrubbing) position
                                    else playerView?.currentPosition ?: position
                                val step = if (forward) 5000 else -5000
                                seekTo((current + step).coerceIn(0, duration))
                            }
                        }
                    }
                },
            active,
            onDismiss,
        ) { transform ->
            if (started && active && !preparingPlayback && !closing) {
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
            ViewerOverlay((controlsVisible || !started) && active, Alignment.Center) {
                IconButton(
                    modifier = Modifier.size(64.dp),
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
                ) {
                    PlaybackIcon(
                        playing = playing,
                        contentDescription =
                            stringResource(
                                if (playing) R.string.video_pause else R.string.video_play
                            ),
                        modifier = Modifier.size(52.dp),
                    )
                }
            }
        }
        ViewerOverlay(active && controlsVisible && started, Alignment.BottomCenter) {
            VideoSeekBar(
                modifier = Modifier.padding(bottom = bottomBarHeight).background(viewerPanelColor),
                position = position,
                duration = duration,
                seekAvailable = seekAvailable,
                sliderInteractions = sliderInteractions,
                onScrub = {
                    lastInteraction++
                    scrubbing = true
                    position = (it * duration).toInt()
                },
                onSeek = {
                    lastInteraction++
                    scrubbing = false
                    seekTo(position)
                },
            )
        }
    }
}

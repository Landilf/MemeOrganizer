package ru.landilf.memeorganizer.presentation.common

import android.graphics.Bitmap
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
    val playback = remember(uri) { VideoPlaybackState() }
    val seekController = playback.seek
    val started = playback.started
    val playing = playback.playing
    val duration = seekController.duration
    val seekAvailable = seekController.available
    val scrubbing = seekController.scrubbing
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

    LaunchedEffect(playback, active) { if (!active) playback.deactivate() }
    LaunchedEffect(playback, started, playing, controlsVisible) {
        while (started && playing && controlsVisible) {
            playback.refresh()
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
            Modifier.fillMaxSize().pointerInput(
                uri,
                active,
                closing,
                started,
                duration,
                seekAvailable,
            ) {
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
                        if (seek) playback.skip(forward)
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
                            playback.attach(this, playbackUri) {
                                if (!currentControlsVisible) currentToggleControls()
                            }
                        }
                    },
                    onRelease = playback::release,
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
                        playback.togglePlayback()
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
                position = seekController.displayedPosition,
                duration = duration,
                seekAvailable = seekAvailable,
                sliderInteractions = sliderInteractions,
                onScrub = {
                    lastInteraction++
                    seekController.scrub(it)
                },
                onSeek = {
                    lastInteraction++
                    seekController.finishScrub()
                },
            )
        }
    }
}

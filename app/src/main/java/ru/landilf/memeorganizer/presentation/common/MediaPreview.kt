package ru.landilf.memeorganizer.presentation.common

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.net.Uri
import android.os.Build
import android.widget.ImageView
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

private suspend fun loadOriginalImage(context: android.content.Context, uri: Uri): Bitmap? =
    withContext(Dispatchers.IO) {
        runCatching {
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            }
            .getOrNull()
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
    bottomBarHeight: Dp = 0.dp,
    onDismiss: () -> Unit,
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
            bottomBarHeight,
            onDismiss,
            onToggleControls,
        )
        return
    }
    Box(modifier) { FullImage(uri, active, onDismiss, onToggleControls) }
}

@Composable
private fun FullImage(
    uri: Uri,
    active: Boolean,
    onDismiss: () -> Unit,
    onToggleControls: () -> Unit,
) {
    val currentToggleControls by rememberUpdatedState(onToggleControls)
    val modifier =
        Modifier.fillMaxSize().pointerInput(uri) {
            detectTapGestures(onTap = { currentToggleControls() })
        }
    if (Build.VERSION.SDK_INT >= 28) {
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
        ZoomableMedia(uri, modifier, active, onDismiss) { transform ->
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
        ZoomableMedia(uri, modifier, active, onDismiss) { transform ->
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
internal fun ZoomableMedia(
    uri: Uri,
    modifier: Modifier,
    active: Boolean,
    onDismiss: () -> Unit,
    content: @Composable BoxScope.(Modifier) -> Unit,
) {
    val currentDismiss by rememberUpdatedState(onDismiss)
    val motion = LocalViewerMotion.current
    val closing = LocalViewerClosing.current
    var scale by remember(uri) { mutableFloatStateOf(1f) }
    var offset by remember(uri) { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val transformState = rememberTransformableState { _, zoom, pan, _ ->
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
            .dismissOnVerticalSwipe(motion, active && !closing && scale == 1f) { currentDismiss() }
            .transformable(state = transformState, canPan = { scale > 1f })
            // Move only the drawing layer so pointer deltas stay in viewport coordinates.
            .graphicsLayer { translationY = if (active) motion.offset else 0f },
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

// The whole tile handles both tap and long press, including the checkbox area.
@Composable
internal fun BoxScope.SelectionIndicator() {
    Checkbox(
        checked = true,
        onCheckedChange = null,
        modifier = Modifier.align(Alignment.TopEnd).padding(AppSpacing.mediaGrid),
    )
}

@Composable
internal fun PreviewCheckbox(name: String, checked: Boolean, onToggle: () -> Unit) {
    val label = stringResource(R.string.media_select_file, name)
    Checkbox(
        checked = checked,
        onCheckedChange = { onToggle() },
        colors =
            CheckboxDefaults.colors(
                checkedColor = MaterialTheme.colorScheme.primary,
                uncheckedColor = MaterialTheme.colorScheme.primary,
                checkmarkColor = MaterialTheme.colorScheme.onPrimary,
            ),
        modifier = Modifier.semantics { contentDescription = label },
    )
}

@Composable
internal fun <T : Any> MediaPager(
    pager: PagerState,
    items: List<T>,
    key: (T) -> Any,
    uri: (T) -> Uri,
    mimeType: (T) -> String?,
    controlsVisible: Boolean = true,
    interactionVersion: Long = 0,
    autoHideEnabled: Boolean = true,
    bottomBarHeight: Dp = 0.dp,
    onDismiss: () -> Unit,
    onToggleControls: () -> Unit,
) {
    HorizontalPager(
        state = pager,
        modifier = Modifier.fillMaxSize(),
        key = { page -> items.getOrNull(page)?.let(key) ?: page },
    ) { page ->
        items.getOrNull(page)?.let { item ->
            FullMedia(
                remember(item) { uri(item) },
                mimeType(item),
                Modifier.fillMaxSize(),
                active = page == pager.settledPage,
                controlsVisible = controlsVisible,
                interactionVersion = interactionVersion,
                autoHideEnabled = autoHideEnabled && !pager.isScrollInProgress,
                bottomBarHeight = bottomBarHeight,
                onDismiss = onDismiss,
                onToggleControls = onToggleControls,
            )
        }
    }
}

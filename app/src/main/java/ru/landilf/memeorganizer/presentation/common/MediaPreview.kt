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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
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
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
internal fun ZoomableMedia(uri: Uri, modifier: Modifier, content: @Composable (Modifier) -> Unit) {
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

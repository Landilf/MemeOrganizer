package ru.landilf.memeorganizer.presentation.theme

import android.app.Activity
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.presentation.common.AppCircularProgressIndicator as CircularProgressIndicator

class ThemeTransitionState
internal constructor(private val view: android.view.View, private val scope: CoroutineScope) {
    internal var bitmap by mutableStateOf<Bitmap?>(null)
    internal var target by mutableStateOf<Boolean?>(null)
    internal var pending by mutableStateOf(false)
    internal val reveal = Animatable(0f)

    fun change(currentDark: Boolean, targetDark: Boolean, apply: () -> Unit) {
        if (pending) return
        val activity = view.context as? Activity
        if (targetDark == currentDark || activity == null || view.width <= 0 || view.height <= 0) {
            apply()
            return
        }
        pending = true
        scope.launch {
            reveal.snapTo(0f)
            val image = createBitmap(view.width, view.height)
            try {
                PixelCopy.request(
                    activity.window,
                    image,
                    { result ->
                        if (result == PixelCopy.SUCCESS) {
                            bitmap = image
                            target = targetDark
                        } else {
                            image.recycle()
                            pending = false
                        }
                        apply()
                    },
                    Handler(Looper.getMainLooper()),
                )
            } catch (_: IllegalArgumentException) {
                image.recycle()
                pending = false
                apply()
            }
        }
    }
}

@Composable
fun rememberThemeTransitionState(): ThemeTransitionState {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    return remember(view, scope) { ThemeTransitionState(view, scope) }
}

@Composable
fun ThemeTransition(
    state: ThemeTransitionState,
    darkTheme: Boolean,
    content: @Composable () -> Unit,
) {
    LaunchedEffect(darkTheme, state.target, state.bitmap) {
        if (state.bitmap != null && state.target == darkTheme) {
            state.reveal.snapTo(0f)
            withFrameNanos {}
            state.reveal.animateTo(1f, animationSpec = tween(500))
            state.bitmap = null
            state.target = null
            state.pending = false
        }
    }
    Box(Modifier.fillMaxSize()) {
        content()
        state.bitmap?.let { bitmap ->
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                modifier =
                    Modifier.fillMaxSize()
                        .drawWithContent {
                            val radius =
                                kotlin.math.hypot(size.width, size.height) * state.reveal.value
                            val path =
                                Path().apply {
                                    addOval(
                                        androidx.compose.ui.geometry.Rect(
                                            -radius,
                                            size.height - radius,
                                            radius,
                                            size.height + radius,
                                        )
                                    )
                                }
                            drawContext.canvas.save()
                            drawContext.canvas.clipPath(path, ClipOp.Difference)
                            drawContent()
                            drawContext.canvas.restore()
                        }
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) awaitPointerEvent().changes.forEach { it.consume() }
                            }
                        },
            )
        }
        if (state.bitmap != null && state.target != darkTheme) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        if (state.pending && state.bitmap == null) {
            Box(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) awaitPointerEvent().changes.forEach { it.consume() }
                    }
                }
            ) {}
        }
    }
}

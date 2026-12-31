package ru.landilf.memeorganizer.presentation.common

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal const val VIEWER_SETTLE_MS = 200

internal fun viewerBackgroundAlpha(offset: Float, height: Float): Float =
    if (height <= 0f) 1f else (1f - abs(offset) / (height * 0.5f)).coerceIn(0f, 1f)

internal enum class SwipeAction {
    Wait,
    Ignore,
    Drag,
    Dismiss,
}

internal class ViewerDismissSwipe(private val slop: Float, private val threshold: Float) {
    private var vertical = false

    fun displacement(dy: Float): Float = sign(dy) * (abs(dy) - slop).coerceAtLeast(0f)

    fun update(dx: Float, dy: Float, released: Boolean): SwipeAction {
        if (!vertical) {
            if (maxOf(abs(dx), abs(dy)) <= slop) return SwipeAction.Wait
            // Once horizontal paging wins, never take over the same gesture.
            if (abs(dy) <= abs(dx)) return SwipeAction.Ignore
            vertical = true
        }
        if (!released) return SwipeAction.Drag
        return if (abs(displacement(dy)) >= threshold && abs(dy) > abs(dx)) SwipeAction.Dismiss
        else SwipeAction.Ignore
    }
}

// Work in viewport heights per second so the same gesture feels similar across displays.
internal class ViewerExit(private val start: Float, height: Float, velocityY: Float) {
    private val direction = sign(start)
    private val distance = (height - abs(start)).coerceAtLeast(0f)
    private val speed = (direction * velocityY).coerceIn(0f, height * 5f)
    private val acceleration = height * 12f
    private val seconds =
        if (distance == 0f) 0f
        else 2f * distance / (speed + sqrt(speed * speed + 2f * acceleration * distance))
    val durationMillis = (seconds * 1000f).roundToInt().coerceAtLeast(1)

    fun position(fraction: Float): Float {
        val time = fraction * seconds
        return start + direction * (speed * time + 0.5f * acceleration * time * time)
    }
}

internal class ViewerSwipeMotion(private val scope: CoroutineScope) {
    var offset by mutableFloatStateOf(0f)
        private set

    val displaced by derivedStateOf { offset != 0f }

    var dismissing by mutableStateOf(false)
        private set

    private var animation: Job? = null

    fun drag(distance: Float) {
        if (dismissing) return
        animation?.cancel()
        animation = null
        offset = distance
    }

    fun dismiss(height: Float, velocityY: Float, onDismiss: () -> Unit) {
        if (dismissing) return
        dismissing = true
        animation?.cancel()
        val exit = ViewerExit(offset, height, velocityY)
        animation =
            scope.launch {
                animate(
                    0f,
                    1f,
                    animationSpec = tween(exit.durationMillis, easing = LinearEasing),
                ) { fraction, _ ->
                    offset = exit.position(fraction)
                }
                onDismiss()
            }
    }

    fun returnToCenter() {
        if (dismissing) return
        animation?.cancel()
        animation =
            scope.launch {
                animate(
                    initialValue = offset,
                    targetValue = 0f,
                    animationSpec = tween(VIEWER_SETTLE_MS, easing = LinearOutSlowInEasing),
                ) { value, _ ->
                    offset = value
                }
            }
    }
}

internal fun Modifier.dismissOnVerticalSwipe(
    motion: ViewerSwipeMotion,
    enabled: Boolean,
    onDismiss: () -> Unit,
): Modifier =
    pointerInput(motion, enabled) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val threshold = minOf(144.dp.toPx(), size.height * 0.2f)
            val velocity = VelocityTracker()
            velocity.addPosition(down.uptimeMillis, down.position)
            val swipe = ViewerDismissSwipe(viewConfiguration.touchSlop, threshold)
            var dragging = false
            try {
                while (true) {
                    val change = awaitPointerEvent().changes.singleOrNull() ?: break
                    if (change.id != down.id || change.isConsumed) break
                    velocity.addPosition(change.uptimeMillis, change.position)
                    val delta = change.position - down.position
                    when (swipe.update(delta.x, delta.y, !change.pressed)) {
                        SwipeAction.Wait -> if (!change.pressed) break
                        SwipeAction.Ignore -> break
                        SwipeAction.Drag -> {
                            dragging = true
                            change.consume()
                            motion.drag(swipe.displacement(delta.y))
                        }
                        SwipeAction.Dismiss -> {
                            change.consume()
                            dragging = false
                            motion.drag(swipe.displacement(delta.y))
                            motion.dismiss(
                                size.height.toFloat(),
                                velocity.calculateVelocity().y,
                                onDismiss,
                            )
                            break
                        }
                    }
                }
            } finally {
                // A second finger, a cancelled gesture or a short drag must not leave a gap.
                if (dragging) motion.returnToCenter()
            }
        }
    }

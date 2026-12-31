package ru.landilf.memeorganizer.presentation.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerDismissSwipeTest {
    private fun swipe() = ViewerDismissSwipe(slop = 8f, threshold = 80f)

    @Test
    fun exitContinuesFromReleaseToTheSameEdgeWithoutReversing() {
        for (direction in listOf(-1f, 1f)) {
            for (speed in listOf(-300f, 0f, 1000f, 9000f)) {
                val exit = ViewerExit(direction * 220f, 1000f, direction * speed)
                var previous = 220f
                assertEquals(previous, direction * exit.position(0f), 0f)
                for (frame in 1..60) {
                    val position = direction * exit.position(frame / 60f)
                    assertTrue(position >= previous)
                    previous = position
                }
                assertEquals(1000f, previous, 0.01f)
            }
        }
    }

    @Test
    fun exitDurationDependsOnSpeedAndRemainingDistance() {
        val slow = ViewerExit(200f, 1000f, 0f)
        val fast = ViewerExit(200f, 1000f, 2000f)
        val nearEdge = ViewerExit(800f, 1000f, 0f)
        assertTrue(slow.durationMillis > fast.durationMillis)
        assertTrue(slow.durationMillis > nearEdge.durationMillis)
        assertEquals(fast.durationMillis, ViewerExit(-200f, 1000f, -2000f).durationMillis)
        assertEquals(200f, slow.position(0f), 0f)
        assertTrue(slow.position(0.25f) < 300f)
    }

    @Test
    fun backgroundRevealsTheGridInEitherDirectionAndResetsOnReturn() {
        assertEquals(1f, viewerBackgroundAlpha(0f, 800f), 0f)
        for (sign in listOf(-1f, 1f)) {
            assertEquals(0.75f, viewerBackgroundAlpha(sign * 100f, 800f), 0f)
            assertEquals(0.5f, viewerBackgroundAlpha(sign * 200f, 800f), 0f)
            assertEquals(0f, viewerBackgroundAlpha(sign * 900f, 800f), 0f)
        }
        assertEquals(1f, viewerBackgroundAlpha(100f, 0f), 0f)
    }

    @Test
    fun bothDirectionsDismissOnlyOnRelease() {
        for (dy in listOf(-88f, 88f)) {
            val gesture = swipe()
            assertEquals(SwipeAction.Drag, gesture.update(12f, dy, false))
            assertEquals(SwipeAction.Dismiss, gesture.update(12f, dy, true))
        }
    }

    @Test
    fun dragTracksTheFingerWithoutJumpingAtTouchSlop() {
        val gesture = swipe()
        assertEquals(0f, gesture.displacement(8f), 0f)
        assertEquals(1f, gesture.displacement(9f), 0f)
        assertEquals(51f, gesture.displacement(59f), 0f)
        assertEquals(0f, gesture.displacement(3f), 0f)
        assertEquals(-32f, gesture.displacement(-40f), 0f)
    }

    @Test
    fun dismissalRequiresEnoughVisibleDisplacement() {
        for (dy in listOf(-87f, 87f)) {
            val gesture = swipe()
            assertEquals(SwipeAction.Drag, gesture.update(0f, dy, false))
            assertEquals(SwipeAction.Ignore, gesture.update(0f, dy, true))
        }
    }

    @Test
    fun smallMovementStillAllowsATap() {
        assertEquals(SwipeAction.Wait, swipe().update(2f, 6f, true))
    }

    @Test
    fun horizontalAndDiagonalGesturesStayWithPager() {
        assertEquals(SwipeAction.Ignore, swipe().update(-24f, 10f, false))
        assertEquals(SwipeAction.Ignore, swipe().update(80f, -80f, true))
    }

    @Test
    fun reversingOrTurningBeforeReleaseCancelsDismissal() {
        val gesture = swipe()
        assertEquals(SwipeAction.Drag, gesture.update(0f, 100f, false))
        assertEquals(SwipeAction.Ignore, gesture.update(4f, 40f, true))
        val turned = swipe()
        assertEquals(SwipeAction.Drag, turned.update(0f, -90f, false))
        assertEquals(SwipeAction.Ignore, turned.update(120f, -100f, true))
    }
}

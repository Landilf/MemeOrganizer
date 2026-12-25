package ru.landilf.memeorganizer.data.indexing

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AdjustableConcurrencyGateTest {
    @Test
    fun cancellingActiveTaskReleasesPermitForWaitingTask() = runTest {
        val gate = AdjustableConcurrencyGate(MutableStateFlow(1))
        val firstStarted = CompletableDeferred<Unit>()
        val secondStarted = CompletableDeferred<Unit>()
        val first = launch {
            gate.withPermit {
                firstStarted.complete(Unit)
                awaitCancellation()
            }
        }
        firstStarted.await()
        val second = launch { gate.withPermit { secondStarted.complete(Unit) } }
        runCurrent()
        assertFalse(secondStarted.isCompleted)
        first.cancelAndJoin()
        secondStarted.await()
        second.join()
    }

    @Test
    fun cancellingWaiterDoesNotConsumeOrReleaseAnotherTasksPermit() = runTest {
        val gate = AdjustableConcurrencyGate(MutableStateFlow(1))
        val release = CompletableDeferred<Unit>()
        val first = launch { gate.withPermit { release.await() } }
        runCurrent()
        val cancelled = launch { gate.withPermit { error("Cancelled task acquired permit") } }
        val nextStarted = CompletableDeferred<Unit>()
        val next = launch { gate.withPermit { nextStarted.complete(Unit) } }
        runCurrent()
        cancelled.cancelAndJoin()
        runCurrent()
        assertFalse(nextStarted.isCompleted)
        release.complete(Unit)
        nextStarted.await()
        first.join()
        next.join()
    }

    @Test
    fun failureReleasesPermitForFollowingTask() = runTest {
        val gate = AdjustableConcurrencyGate(MutableStateFlow(1))
        val result = runCatching { gate.withPermit { error("processing failed") } }
        assertTrue(result.isFailure)
        var acquired = false
        gate.withPermit { acquired = true }
        assertTrue(acquired)
    }

    @Test
    fun changingLimitAllowsOrDelaysWaitingTasks() = runTest {
        val limit = MutableStateFlow(1)
        val gate = AdjustableConcurrencyGate(limit)
        val releaseFirst = CompletableDeferred<Unit>()
        val releaseSecond = CompletableDeferred<Unit>()
        var secondStarted = false
        var thirdStarted = false
        val first = launch { gate.withPermit { releaseFirst.await() } }
        runCurrent()
        val second = launch {
            gate.withPermit {
                secondStarted = true
                releaseSecond.await()
            }
        }
        runCurrent()
        assertFalse(secondStarted)
        limit.value = 2
        runCurrent()
        assertTrue(secondStarted)
        limit.value = 1
        val third = launch { gate.withPermit { thirdStarted = true } }
        releaseFirst.complete(Unit)
        runCurrent()
        assertFalse(thirdStarted)
        releaseSecond.complete(Unit)
        runCurrent()
        assertTrue(thirdStarted)
        first.join()
        second.join()
        third.join()
    }
}

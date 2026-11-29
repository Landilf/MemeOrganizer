package ru.landilf.memeorganizer.data.indexing

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
    fun changingLimitAllowsOrDelaysWaitingTasks() = runTest {
        val limit = MutableStateFlow(1)
        val gate = AdjustableConcurrencyGate(limit)
        val releaseFirst = CompletableDeferred<Unit>()
        val releaseSecond = CompletableDeferred<Unit>()
        var secondStarted = false
        var thirdStarted = false
        val first = launch { gate.withPermit { releaseFirst.await() } }
        runCurrent()
        val second = launch { gate.withPermit { secondStarted = true; releaseSecond.await() } }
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

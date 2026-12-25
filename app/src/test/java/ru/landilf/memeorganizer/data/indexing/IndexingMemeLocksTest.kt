package ru.landilf.memeorganizer.data.indexing

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class IndexingMemeLocksTest {
    @Test
    fun replacementWaitsForPreviousWorkerWhileOtherMemesContinue() = runTest {
        val locks = IndexingMemeLocks()
        val release = CompletableDeferred<Unit>()
        val first = launch { locks.withPermit(1) { release.await() } }
        runCurrent()
        var replacementStarted = false
        var otherStarted = false
        val replacement = launch { locks.withPermit(1) { replacementStarted = true } }
        val other = launch { locks.withPermit(2) { otherStarted = true } }
        runCurrent()
        assertFalse(replacementStarted)
        assertTrue(otherStarted)
        release.complete(Unit)
        first.join()
        replacement.join()
        other.join()
        assertTrue(replacementStarted)
    }

    @Test
    fun cancellingPreviousWorkerReleasesMemeLock() = runTest {
        val locks = IndexingMemeLocks()
        val first = launch { locks.withPermit(1) { kotlinx.coroutines.awaitCancellation() } }
        runCurrent()
        var started = false
        val next = launch { locks.withPermit(1) { started = true } }
        runCurrent()
        assertFalse(started)
        first.cancelAndJoin()
        next.join()
        assertTrue(started)
    }
}

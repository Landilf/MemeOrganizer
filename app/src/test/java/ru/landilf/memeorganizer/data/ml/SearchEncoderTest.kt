package ru.landilf.memeorganizer.data.ml

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class SearchEncoderTest {
    private class Engine : AutoCloseable {
        var closed = false
        override fun close() {
            check(!closed)
            closed = true
        }
    }

    @Test
    fun concurrentQueryReusesWarmupAndUpdateReleasesOldEngine() = runBlocking {
        withTimeout(5000) {
            val session = SearchEncoder<Any, Engine> { throw it }
            val model = Any()
            val ready = CompletableDeferred<Unit>()
            val engine = Engine()
            session.enter()
            val warmup = async(start = CoroutineStart.UNDISPATCHED) {
                session.use(model, { ready.await(); engine }) { _, reused -> assertFalse(reused) }
            }
            val query = async(start = CoroutineStart.UNDISPATCHED) {
                session.use(model, { error("Opened twice") }) { active, reused ->
                    assertTrue(reused)
                    assertSame(engine, active)
                }
            }
            ready.complete(Unit)
            warmup.await()
            query.await()
            session.invalidate()
            assertTrue(engine.closed)
            val next = session.use(Any(), { Engine() }) { active, _ -> active }
            assertFalse(next.closed)
            session.leave()
            assertTrue(next.closed)
        }
    }

    @Test
    fun replacingQueryDuringEncodingKeepsWarmSession() = runBlocking {
        withTimeout(5000) {
            val session = SearchEncoder<Any, Engine> { throw it }
            val model = Any()
            session.enter()
            val engine = session.use(model, { Engine() }) { active, _ -> active }
            val typing = async(start = CoroutineStart.UNDISPATCHED) {
                session.use(model, { error("Lost warmup") }) { _, _ -> awaitCancellation() }
            }
            typing.cancelAndJoin()
            assertTrue(typing.isCancelled)
            session.use(model, { error("Reopened after cancellation") }) { active, reused ->
                assertTrue(reused)
                assertSame(engine, active)
                assertFalse(active.closed)
            }
            session.leave()
            assertTrue(engine.closed)
        }
    }

    @Test
    fun encodingFailureDiscardsSession() = runBlocking {
        val session = SearchEncoder<Any, Engine> { throw it }
        val model = Any()
        val engine = Engine()
        session.enter()
        val failure = IllegalStateException("Inference failed")
        val result = runCatching { session.use(model, { engine }) { _, _ -> throw failure } }
        assertSame(failure, result.exceptionOrNull())
        assertTrue(engine.closed)
        session.use(model, { Engine() }) { _, reused -> assertFalse(reused) }
        session.leave()
    }

    @Test
    fun leavingDuringOpenReleasesEngineAfterUse() = runBlocking {
        withTimeout(5000) {
            val session = SearchEncoder<Any, Engine> { throw it }
            val ready = CompletableDeferred<Unit>()
            val engine = Engine()
            session.enter()
            val warmup = async(start = CoroutineStart.UNDISPATCHED) {
                session.use(Any(), { ready.await(); engine }) { active, _ -> assertFalse(active.closed) }
            }
            warmup.cancel()
            ready.complete(Unit)
            warmup.join()
            session.leave()
            assertTrue(engine.closed)
        }
    }
}

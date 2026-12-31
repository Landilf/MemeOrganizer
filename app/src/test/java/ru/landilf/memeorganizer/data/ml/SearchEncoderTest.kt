package ru.landilf.memeorganizer.data.ml

import kotlin.time.Duration.Companion.seconds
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
    fun lastScreenLeavingClosesEngineButEarlierExitKeepsItWarm() = runBlocking {
        val session = SearchEncoder<Any, Engine> { throw it }
        val model = Any()
        session.enter()
        session.enter()
        val engine = session.use(model, { Engine() }) { active, _ -> active }
        session.leave()
        assertFalse(engine.closed)
        session.use(model, { error("Engine reopened while a screen is active") }) { active, reused
            ->
            assertTrue(reused)
            assertSame(engine, active)
        }
        session.leave()
        assertTrue(engine.closed)
    }

    @Test
    fun switchingModelClosesOldEngineBeforeOpeningNewOne() = runBlocking {
        val session = SearchEncoder<Any, Engine> { throw it }
        session.enter()
        val old = session.use(Any(), { Engine() }) { active, _ -> active }
        val replacement =
            session.use(
                Any(),
                {
                    assertTrue(old.closed)
                    Engine()
                },
            ) { active, reused ->
                assertFalse(reused)
                active
            }
        assertFalse(replacement.closed)
        session.leave()
        assertTrue(replacement.closed)
    }

    @Test
    fun invalidateWaitsForActiveQueryBeforeClosingEngine() = runBlocking {
        withTimeout(5.seconds) {
            val session = SearchEncoder<Any, Engine> { throw it }
            val finish = CompletableDeferred<Unit>()
            val entered = CompletableDeferred<Unit>()
            val engine = Engine()
            session.enter()
            val query =
                async(start = CoroutineStart.UNDISPATCHED) {
                    session.use(Any(), { engine }) { active, _ ->
                        entered.complete(Unit)
                        finish.await()
                        assertFalse(active.closed)
                    }
                }
            entered.await()
            val invalidation = async(start = CoroutineStart.UNDISPATCHED) { session.invalidate() }
            assertFalse(invalidation.isCompleted)
            finish.complete(Unit)
            query.await()
            invalidation.await()
            assertTrue(engine.closed)
            session.leave()
        }
    }

    @Test
    fun concurrentQueryReusesWarmupAndUpdateReleasesOldEngine() = runBlocking {
        withTimeout(5.seconds) {
            val session = SearchEncoder<Any, Engine> { throw it }
            val model = Any()
            val ready = CompletableDeferred<Unit>()
            val engine = Engine()
            session.enter()
            val warmup =
                async(start = CoroutineStart.UNDISPATCHED) {
                    session.use(
                        model,
                        {
                            ready.await()
                            engine
                        },
                    ) { _, reused ->
                        assertFalse(reused)
                    }
                }
            val query =
                async(start = CoroutineStart.UNDISPATCHED) {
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
        withTimeout(5.seconds) {
            val session = SearchEncoder<Any, Engine> { throw it }
            val model = Any()
            session.enter()
            val engine = session.use(model, { Engine() }) { active, _ -> active }
            val typing =
                async(start = CoroutineStart.UNDISPATCHED) {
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
        withTimeout(5.seconds) {
            val session = SearchEncoder<Any, Engine> { throw it }
            val ready = CompletableDeferred<Unit>()
            val engine = Engine()
            session.enter()
            val warmup =
                async(start = CoroutineStart.UNDISPATCHED) {
                    session.use(
                        Any(),
                        {
                            ready.await()
                            engine
                        },
                    ) { active, _ ->
                        assertFalse(active.closed)
                    }
                }
            warmup.cancel()
            ready.complete(Unit)
            warmup.join()
            session.leave()
            assertTrue(engine.closed)
        }
    }
}

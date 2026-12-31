package ru.landilf.memeorganizer.data.ml

import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ModelFileAccessTest {
    @Test
    fun activationWaitsForNestedIndexingAndBlocksNewReaders() = runBlocking {
        withTimeout(5.seconds) {
            val access = ModelFileAccess()
            var version = 1
            val finish = CompletableDeferred<Unit>()
            val indexing =
                async(start = CoroutineStart.UNDISPATCHED) {
                    access.read {
                        finish.await()
                        access.read { version }
                    }
                }
            assertEquals(1, access.read { version })
            val update =
                async(start = CoroutineStart.UNDISPATCHED) { access.activate { version = 2 } }
            val search = async(start = CoroutineStart.UNDISPATCHED) { access.read { version } }
            assertFalse(update.isCompleted)
            finish.complete(Unit)
            assertEquals(1, indexing.await())
            update.await()
            assertEquals(2, search.await())
        }
    }

    @Test
    fun cancellationReleasesWaitingInstallerAndReader() = runBlocking {
        withTimeout(5.seconds) {
            val access = ModelFileAccess()
            val reader =
                async(start = CoroutineStart.UNDISPATCHED) { access.read { awaitCancellation() } }
            val update =
                async(start = CoroutineStart.UNDISPATCHED) {
                    access.activate { error("Cancelled installation must not activate") }
                }
            update.cancelAndJoin()
            assertEquals(1, access.read { 1 })
            reader.cancelAndJoin()
            assertEquals(2, access.activate { 2 })
        }
    }

    @Test
    fun cancelledReaderLetsWaitingActivationProceed() = runBlocking {
        withTimeout(5.seconds) {
            val access = ModelFileAccess()
            val entered = CompletableDeferred<Unit>()
            val reader = async {
                access.read {
                    entered.complete(Unit)
                    awaitCancellation()
                }
            }
            entered.await()
            val activation =
                async(start = CoroutineStart.UNDISPATCHED) { access.activate { "new" } }
            assertFalse(activation.isCompleted)
            reader.cancelAndJoin()
            assertEquals("new", activation.await())
        }
    }

    @Test
    fun failedActivationReleasesWaitingReadersAndPreservesCurrentVersion() = runBlocking {
        withTimeout(5.seconds) {
            val access = ModelFileAccess()
            var version = 1
            val entered = CompletableDeferred<Unit>()
            val finish = CompletableDeferred<Unit>()
            val activation = async {
                runCatching {
                    access.activate {
                        entered.complete(Unit)
                        finish.await()
                        error("validation failed")
                    }
                }
            }
            entered.await()
            val reader = async(start = CoroutineStart.UNDISPATCHED) { access.read { version } }
            assertFalse(reader.isCompleted)
            finish.complete(Unit)
            assertEquals("validation failed", activation.await().exceptionOrNull()?.message)
            assertEquals(1, reader.await())
            access.activate { version = 2 }
            assertEquals(2, access.read { version })
        }
    }
}

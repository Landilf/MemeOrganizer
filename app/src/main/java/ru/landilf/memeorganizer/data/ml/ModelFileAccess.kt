package ru.landilf.memeorganizer.data.ml

import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Readers can run concurrently. Once activation queues, only existing readers may finish. */
internal class ModelFileAccess {
    private val admission = Mutex()
    private val readers = ConcurrentHashMap.newKeySet<CompletableDeferred<Unit>>()

    private class Reader(val owner: ModelFileAccess) : AbstractCoroutineContextElement(Key) {
        companion object Key : CoroutineContext.Key<Reader>
    }

    suspend fun <T> read(block: suspend () -> T): T {
        // An indexing worker also calls the search repository for the same file.
        if (currentCoroutineContext()[Reader]?.owner === this) return block()
        val finished = CompletableDeferred<Unit>()
        admission.withLock { readers.add(finished) }
        try {
            return withContext(Dispatchers.IO + Reader(this)) { block() }
        } finally {
            finished.complete(Unit)
            readers.remove(finished)
        }
    }

    suspend fun <T> activate(block: suspend () -> T): T =
        admission.withLock {
            for (reader in readers) reader.await()
            block()
        }
}

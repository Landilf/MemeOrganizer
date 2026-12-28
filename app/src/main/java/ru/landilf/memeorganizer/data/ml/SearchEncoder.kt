package ru.landilf.memeorganizer.data.ml

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** File access must be acquired before this lock, never while holding it. */
internal class SearchEncoder<M : Any, E : AutoCloseable>(
    private val onCloseError: (Exception) -> Unit
) {
    private val lock = Mutex()
    private var screens = 0
    private var model: M? = null
    private var engine: E? = null

    suspend fun enter() = lock.withLock { screens += 1 }

    suspend fun leave() =
        withContext(NonCancellable + Dispatchers.IO) {
            lock.withLock {
                screens -= 1
                if (screens == 0) closeEngine()
            }
        }

    suspend fun invalidate() = lock.withLock { closeEngine() }

    private fun closeEngine() {
        val previous = engine
        engine = null
        model = null
        try {
            previous?.close()
        } catch (error: Exception) {
            onCloseError(error)
        }
    }

    suspend fun <T> use(source: M, open: suspend () -> E, block: suspend (E, Boolean) -> T): T =
        lock.withLock {
            if (model !== source) closeEngine()
            val existing = engine
            // Native open cannot be interrupted. Keep ownership even if the screen exits mid-open.
            val current = existing ?: withContext(NonCancellable) { open() }
            engine = current
            model = source
            try {
                block(current, existing != null)
            } catch (cancelled: CancellationException) {
                // Typing replaces the query, but the visible screen still owns the session.
                throw cancelled
            } catch (error: Throwable) {
                closeEngine()
                throw error
            } finally {
                if (screens == 0) closeEngine()
            }
        }
}

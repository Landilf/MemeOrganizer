package ru.landilf.memeorganizer.data.indexing

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class AdjustableConcurrencyGate(private val limit: Flow<Int>) {
    private val active = MutableStateFlow(0)
    private val mutex = Mutex()

    suspend fun <T> withPermit(block: suspend () -> T): T {
        while (true) {
            combine(limit, active) { maximum, count -> count < maximum }.first { it }
            val acquired =
                mutex.withLock {
                    if (active.value < limit.first()) {
                        active.value++
                        true
                    } else false
                }
            if (acquired) break
        }
        try {
            return block()
        } finally {
            withContext(NonCancellable) { mutex.withLock { active.value-- } }
        }
    }
}

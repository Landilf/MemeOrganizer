package ru.landilf.memeorganizer.presentation.search

import java.io.IOException
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import ru.landilf.memeorganizer.data.settings.SearchHistory
import ru.landilf.memeorganizer.fixtures.MainDispatcherRule

@OptIn(ExperimentalCoroutinesApi::class)
class SearchHistoryViewModelTest {
    @get:Rule val mainDispatcher = MainDispatcherRule()

    @Test
    fun failedReadsBackOffAndResumeLiveUpdates() = runTest {
        val stored = MutableStateFlow(SearchHistory())
        var attempts = 0
        val history = flow {
            if (++attempts < 3) throw IOException()
            emitAll(stored)
        }
        val vm = SearchHistoryViewModel(history, {}) { stored.value = it(stored.value) }
        runCurrent()
        assertTrue(vm.state.value.historyError)
        vm.record("one")
        advanceTimeBy(3.seconds)
        assertEquals(2, attempts)
        assertTrue(vm.state.value.historyError)
        runCurrent()
        assertFalse(vm.state.value.historyError)
        assertEquals(listOf("one"), vm.state.value.recentQueries(""))
        vm.clearHistory()
        runCurrent()
        assertTrue(vm.state.value.recentQueries("").isEmpty())
    }

    @Test
    fun readRecoveryPreservesWriteFailureUntilNextSuccessfulEdit() = runTest {
        val initial = SearchHistory(queries = listOf("saved"))
        var first = true
        val history = flow {
            emit(initial)
            if (first) {
                first = false
                throw IOException()
            }
        }
        var failWrite = true
        val vm = SearchHistoryViewModel(history, {}) { if (failWrite) throw IOException() }
        vm.clearHistory()
        runCurrent()
        assertEquals(initial, vm.state.value.history)
        assertTrue(vm.state.value.readError)
        advanceUntilIdle()
        assertFalse(vm.state.value.readError)
        assertTrue(vm.state.value.historyError)
        failWrite = false
        vm.clearHistory()
        runCurrent()
        assertFalse(vm.state.value.historyError)
    }

    @Test
    fun cancellationDoesNotRetryOrReportFailure() = runTest {
        var attempts = 0
        val history =
            flow<SearchHistory> {
                attempts++
                throw CancellationException()
            }
        val vm = SearchHistoryViewModel(history, { fail() }) { throw CancellationException() }
        vm.clearHistory()
        advanceUntilIdle()
        assertEquals(1, attempts)
        assertFalse(vm.state.value.historyError)
    }
}

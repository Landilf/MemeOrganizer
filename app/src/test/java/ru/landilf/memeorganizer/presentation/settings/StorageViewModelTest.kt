package ru.landilf.memeorganizer.presentation.settings

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.repository.StorageChanged
import ru.landilf.memeorganizer.domain.repository.StorageEntry
import ru.landilf.memeorganizer.domain.repository.StorageGroup
import ru.landilf.memeorganizer.domain.repository.StorageReport
import ru.landilf.memeorganizer.domain.repository.StorageRepository
import ru.landilf.memeorganizer.fixtures.MainDispatcherRule

class StorageViewModelTest {
    @get:Rule val main = MainDispatcherRule()
    private val snapshot =
        object : StorageReport {
            override val bytes = emptyMap<StorageGroup, Long>()
            override val total = 0L
            override val available = 0L
            override val otherFiles = emptyList<StorageEntry>()
        }

    @Test
    fun confirmationCancelsScanAndRejectsDuplicateCleanup() =
        runTest(main.dispatcher) {
            var scans = 0
            var clears = 0
            var cancelled = false
            val storage =
                object : StorageRepository {
                    override suspend fun report(): StorageReport {
                        if (++scans == 1) {
                            try {
                                awaitCancellation()
                            } finally {
                                cancelled = true
                            }
                        }
                        return snapshot
                    }

                    override suspend fun clear(group: StorageGroup, report: StorageReport) {
                        assertSame(snapshot, report)
                        clears++
                        throw StorageChanged()
                    }
                }
            val vm = StorageViewModel(storage)
            vm.refresh()
            testScheduler.runCurrent()
            assertTrue(vm.state.value.busy)
            assertFalse(vm.state.value.clearing)
            val request = PendingCleanup(StorageGroup.SafetyCopy, snapshot)
            vm.clear(request)
            vm.clear(request)
            assertTrue(vm.state.value.clearing)
            testScheduler.advanceUntilIdle()
            assertTrue(cancelled)
            assertEquals(1, clears)
            assertEquals(2, scans)
            assertEquals(
                StorageState(report = snapshot, notice = R.string.storage_changed),
                vm.state.value,
            )
        }
}

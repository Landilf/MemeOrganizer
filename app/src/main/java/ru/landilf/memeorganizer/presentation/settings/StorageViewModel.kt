package ru.landilf.memeorganizer.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.domain.repository.DownloadInProgress
import ru.landilf.memeorganizer.domain.repository.IndexingInProgress
import ru.landilf.memeorganizer.domain.repository.StorageChanged
import ru.landilf.memeorganizer.domain.repository.StorageGroup
import ru.landilf.memeorganizer.domain.repository.StorageReport
import ru.landilf.memeorganizer.domain.repository.StorageRepository

internal class PendingCleanup(val group: StorageGroup, val report: StorageReport)

internal data class StorageState(
    val report: StorageReport? = null,
    val busy: Boolean = false,
    val clearing: Boolean = false,
    val notice: Int? = null,
)

@HiltViewModel
internal class StorageViewModel @Inject constructor(private val storage: StorageRepository) :
    ViewModel() {
    private val current = MutableStateFlow(StorageState())
    val state = current.asStateFlow()
    private var operation: Job? = null

    fun dismiss() {
        current.value = current.value.copy(notice = null)
    }

    fun refresh() {
        if (current.value.busy) return
        runOperation(null)
    }

    fun clear(request: PendingCleanup) {
        if (current.value.clearing) return
        // A confirmation takes priority over a read-only scan.
        operation?.cancel()
        runOperation(request)
    }

    private fun runOperation(request: PendingCleanup?) {
        val clear = request?.group
        current.value = current.value.copy(busy = true, clearing = clear != null, notice = null)
        operation =
            viewModelScope.launch {
                val notice =
                    try {
                        if (request != null) storage.clear(request.group, request.report)
                        when (clear) {
                            null -> null
                            StorageGroup.Index -> R.string.storage_reindex
                            else -> R.string.storage_done
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: StorageChanged) {
                        R.string.storage_changed
                    } catch (_: IndexingInProgress) {
                        R.string.storage_index_busy
                    } catch (_: DownloadInProgress) {
                        R.string.storage_download_busy
                    } catch (e: Exception) {
                        AppLogger.app {
                            "storage.clear.failed group=$clear type=${e.javaClass.simpleName}"
                        }
                        R.string.storage_clear_error
                    }
                try {
                    current.value = StorageState(report = storage.report(), notice = notice)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLogger.app { "storage.scan.failed type=${e.javaClass.simpleName}" }
                    current.value = StorageState(notice = R.string.storage_scan_error)
                }
            }
    }
}

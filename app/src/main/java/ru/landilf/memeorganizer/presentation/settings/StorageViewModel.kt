package ru.landilf.memeorganizer.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.data.ml.GitHubModelUpdater
import ru.landilf.memeorganizer.data.storage.IndexingInProgress
import ru.landilf.memeorganizer.data.storage.StorageGroup
import ru.landilf.memeorganizer.data.storage.StorageManager
import ru.landilf.memeorganizer.data.storage.StorageReport

internal data class StorageState(
    val report: StorageReport? = null,
    val busy: Boolean = false,
    val notice: Int? = null,
)

@HiltViewModel
internal class StorageViewModel @Inject constructor(private val storage: StorageManager) :
    ViewModel() {
    private val current = MutableStateFlow(StorageState())
    val state = current.asStateFlow()

    fun dismiss() {
        current.value = current.value.copy(notice = null)
    }

    fun refresh(clear: StorageGroup? = null) {
        if (current.value.busy) return
        current.value = current.value.copy(busy = true, notice = null)
        viewModelScope.launch {
            val notice =
                try {
                    if (clear != null) storage.clear(clear)
                    when (clear) {
                        null -> null
                        StorageGroup.Index -> R.string.storage_reindex
                        else -> R.string.storage_done
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: IndexingInProgress) {
                    R.string.storage_index_busy
                } catch (_: GitHubModelUpdater.DownloadInProgress) {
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

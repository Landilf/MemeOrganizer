package ru.landilf.memeorganizer.presentation.library

import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.data.indexing.ActiveIndexingStages
import ru.landilf.memeorganizer.data.indexing.IndexingEstimateData
import ru.landilf.memeorganizer.data.indexing.IndexingEstimateSource
import ru.landilf.memeorganizer.data.update.UpdateHistoryStore
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingProgress
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingRun
import ru.landilf.memeorganizer.domain.repository.MediaIndexingRepository

data class IndexingFailureState(val memeId: Long, val reason: String)

internal class LibraryIndexing(
    private val scope: CoroutineScope,
    private val mediaIndexingRepository: MediaIndexingRepository,
    activeIndexingStages: ActiveIndexingStages,
    indexingEstimateSource: IndexingEstimateSource,
    private val updateHistory: UpdateHistoryStore,
) {
    val indexingStages = activeIndexingStages.stages
    val indexingEstimateData =
        indexingEstimateSource.estimates
            .map<IndexingEstimateData, IndexingEstimateData?> { it }
            .stateIn(scope, SharingStarted.WhileSubscribed(5.seconds), null)

    val indexingStatuses =
        mediaIndexingRepository
            .observeStatuses()
            .stateIn(scope, SharingStarted.WhileSubscribed(5.seconds), emptyMap())
    val indexingRuns: StateFlow<List<MediaIndexingRun>?> =
        mediaIndexingRepository
            .observeRuns()
            .stateIn(scope, SharingStarted.WhileSubscribed(5.seconds), null)
    val updateRuns =
        updateHistory
            .observe()
            .stateIn(scope, SharingStarted.WhileSubscribed(5.seconds), emptyList())
    val indexingProgress =
        indexingRuns
            .map { runs -> MediaIndexingProgress.from(runs.orEmpty().filter { it.isActive }) }
            .stateIn(scope, SharingStarted.WhileSubscribed(5.seconds), null)
    val indexingQueuePaused =
        mediaIndexingRepository
            .observeQueuePaused()
            .stateIn(scope, SharingStarted.WhileSubscribed(5.seconds), false)
    private val _indexingHistoryClearError = MutableStateFlow(false)
    val indexingHistoryClearError = _indexingHistoryClearError.asStateFlow()
    private val _manualIndexingInProgress = MutableStateFlow(false)
    val manualIndexingInProgress = _manualIndexingInProgress.asStateFlow()
    private val _indexingFailure = MutableStateFlow<IndexingFailureState?>(null)
    val indexingFailure = _indexingFailure.asStateFlow()

    fun clearIndexingHistory() {
        _indexingHistoryClearError.value = false
        scope.launch {
            try {
                mediaIndexingRepository.clearFinishedRuns()
                updateHistory.clear()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AppLogger.mlError(error) { "media_indexing.history_clear.failed" }
                _indexingHistoryClearError.value = true
            }
        }
    }

    fun dismissIndexingHistoryClearError() {
        _indexingHistoryClearError.value = false
    }

    fun scheduleManualIndexing(
        memeIds: List<Long>,
        onScheduled: (Int) -> Unit,
        onError: () -> Unit,
    ) {
        if (_manualIndexingInProgress.value) return
        _manualIndexingInProgress.value = true
        scope.launch {
            try {
                val count = mediaIndexingRepository.enqueueAll(memeIds)
                onScheduled(count)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AppLogger.app {
                    "media_indexing.manual_schedule.failed type=${error.javaClass.simpleName}"
                }
                onError()
            } finally {
                _manualIndexingInProgress.value = false
            }
        }
    }

    private var queueOperation: Job? = null

    private fun enqueueQueueOperation(action: suspend () -> Unit) {
        val previous = queueOperation
        queueOperation =
            scope.launch {
                previous?.join()
                action()
            }
    }

    fun pauseIndexingQueue() {
        enqueueQueueOperation { mediaIndexingRepository.pauseQueue() }
    }

    fun resumeIndexingQueue() {
        enqueueQueueOperation { mediaIndexingRepository.resumeQueue() }
    }

    fun cancelIndexingQueue() {
        enqueueQueueOperation { mediaIndexingRepository.cancelQueue() }
    }

    fun openIndexingFailure(memeId: Long) {
        scope.launch {
            val reason = mediaIndexingRepository.failureReason(memeId) ?: return@launch
            _indexingFailure.value = IndexingFailureState(memeId, reason)
        }
    }

    fun dismissIndexingFailure() {
        _indexingFailure.value = null
    }

    fun retryIndexingFailure() {
        val failure = _indexingFailure.value ?: return
        scope.launch {
            if (mediaIndexingRepository.retryFailed(failure.memeId)) {
                _indexingFailure.value = null
            }
        }
    }
}

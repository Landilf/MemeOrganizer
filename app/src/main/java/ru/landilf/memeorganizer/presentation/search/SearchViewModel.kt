package ru.landilf.memeorganizer.presentation.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.data.logging.SearchActionLogWriter
import ru.landilf.memeorganizer.domain.model.search.MemeSearchResult
import ru.landilf.memeorganizer.domain.usecase.search.PrepareMemeSearchUseCase
import ru.landilf.memeorganizer.domain.usecase.search.SearchMemesUseCase

data class SearchUiState(
    val query: String = "",
    val submitted: Boolean = false,
    val modelAvailable: Boolean = false,
    val preparing: Boolean = true,
    val results: List<MemeSearchResult> = emptyList(),
    val error: Boolean = false,
    val showProcessingHint: Boolean = false,
)

@HiltViewModel
class SearchViewModel
internal constructor(
    private val prepareSearch: PrepareMemeSearchUseCase,
    private val searchMemes: SearchMemesUseCase,
    private val searchActionLog: SearchActionLogWriter,
    private val reportError: (Throwable, () -> String) -> Unit,
) : ViewModel() {
    @Inject
    constructor(
        prepareSearch: PrepareMemeSearchUseCase,
        searchMemes: SearchMemesUseCase,
        searchActionLog: SearchActionLogWriter,
    ) : this(prepareSearch, searchMemes, searchActionLog, AppLogger::mlError)

    private val _state = MutableStateFlow(SearchUiState())
    val state = _state.asStateFlow()
    private var queryJob: Job? = null
    private val actedSearchIds = mutableSetOf<String>()

    init {
        viewModelScope.launch {
            try {
                val preparation = prepareSearch()
                _state.update {
                    it.copy(
                        modelAvailable = preparation.modelAvailable,
                        preparing = false,
                        submitted = it.submitted && preparation.modelAvailable,
                    )
                }
                if (_state.value.submitted) {
                    startSearch(_state.value.query)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                reportError(error) { "search.prepare.failed" }
                _state.update { it.copy(preparing = false, error = true, submitted = false) }
            }
        }
    }

    suspend fun keepEncoderReady() = prepareSearch.keepEncoderReady()

    fun removeResults(ids: Set<Long>) {
        _state.update { state ->
            state.copy(results = state.results.filterNot { it.meme.id in ids })
        }
    }

    fun updateQuery(query: String, searchAsYouType: Boolean = false) {
        if (query == state.value.query) return
        _state.value.results
            .firstOrNull()
            ?.takeIf { it.searchId !in actedSearchIds }
            ?.let { result ->
                actedSearchIds += result.searchId
                viewModelScope.launch {
                    searchActionLog.record(
                        searchId = result.searchId,
                        actionType = "reformulate",
                        impressionAtMs = result.impressionAtMs,
                    )
                }
            }
        _state.update {
            it.copy(
                query = query,
                results = emptyList(),
                submitted = false,
                preparing = !it.modelAvailable && it.preparing,
                error = false,
                showProcessingHint = false,
            )
        }
        queryJob?.cancel()
        if (searchAsYouType) submitQuery()
    }

    fun submitQuery() {
        val current = state.value
        if (current.submitted && current.preparing) return
        if (current.query.isBlank() || (!current.modelAvailable && !current.preparing)) return
        if (!current.modelAvailable) {
            _state.update { it.copy(submitted = true) }
            return
        }
        startSearch(current.query)
    }

    private fun startSearch(query: String) {
        queryJob?.cancel()
        _state.update {
            it.copy(
                submitted = true,
                preparing = true,
                results = emptyList(),
                error = false,
                showProcessingHint = false,
            )
        }
        queryJob =
            viewModelScope.launch {
                delay(200.milliseconds)
                try {
                    val results = searchMemes(query)
                    ensureActive()
                    _state.update { state ->
                        if (state.query == query) state.copy(results = results, preparing = false)
                        else state
                    }
                    if (results.isEmpty() && _state.value.query == query) {
                        observeProcessingHint(query)
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    ensureActive()
                    reportError(error) { "search.query.failed" }
                    _state.update { state ->
                        if (state.query == query) state.copy(preparing = false, error = true)
                        else state
                    }
                }
            }
    }

    private suspend fun observeProcessingHint(query: String) {
        try {
            searchMemes.observeNeedsProcessing().collect { needed ->
                _state.update { state ->
                    if (state.query == query) state.copy(showProcessingHint = needed) else state
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            reportError(error) { "search.processing_hint.failed" }
        }
    }

    fun open(result: MemeSearchResult) {
        actedSearchIds += result.searchId
        viewModelScope.launch {
            searchActionLog.record(
                searchId = result.searchId,
                actionType = "open",
                impressionAtMs = result.impressionAtMs,
                fileHash = result.meme.contentHash,
                rank = result.rank,
            )
        }
    }

    fun abandonCurrentSearch() {
        _state.value.results
            .firstOrNull()
            ?.takeIf { it.searchId !in actedSearchIds }
            ?.let { result ->
                actedSearchIds += result.searchId
                viewModelScope.launch {
                    searchActionLog.record(
                        searchId = result.searchId,
                        actionType = "abandon",
                        impressionAtMs = result.impressionAtMs,
                    )
                }
            }
    }
}

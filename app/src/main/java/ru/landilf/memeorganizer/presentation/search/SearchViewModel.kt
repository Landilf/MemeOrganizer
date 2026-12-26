package ru.landilf.memeorganizer.presentation.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.core.logging.SearchActionLogWriter
import ru.landilf.memeorganizer.domain.model.search.MemeSearchResult
import ru.landilf.memeorganizer.domain.usecase.search.PrepareMemeSearchUseCase
import ru.landilf.memeorganizer.domain.usecase.search.SearchMemesUseCase

data class SearchUiState(
    val query: String = "",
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
                    it.copy(modelAvailable = preparation.modelAvailable, preparing = false)
                }
                if (preparation.modelAvailable && _state.value.query.isNotBlank()) {
                    updateQuery(_state.value.query)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                reportError(error) { "search.prepare.failed" }
                _state.update { it.copy(preparing = false, error = true) }
            }
        }
    }

    suspend fun keepEncoderReady() = prepareSearch.keepEncoderReady()

    fun updateQuery(query: String) {
        val shouldSearch = query.isNotBlank() && _state.value.modelAvailable
        _state.value.results
            .firstOrNull()
            ?.takeIf { it.searchId !in actedSearchIds && query != _state.value.query }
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
                preparing = shouldSearch || (!it.modelAvailable && it.preparing),
                error = false,
                showProcessingHint = false,
            )
        }
        queryJob?.cancel()
        if (!shouldSearch) return
        queryJob =
            viewModelScope.launch {
                delay(200)
                try {
                    val results = searchMemes(query)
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

package ru.landilf.memeorganizer.presentation.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.data.settings.SearchHistory
import ru.landilf.memeorganizer.data.settings.SearchHistoryStore

data class SearchHistoryUiState(
    val history: SearchHistory? = null,
    val readError: Boolean = false,
    val writeError: Boolean = false,
) {
    val historyError: Boolean
        get() = readError || writeError

    fun recentQueries(query: String): List<String> =
        if (query.isBlank()) history?.queries.orEmpty() else emptyList()
}

@HiltViewModel
class SearchHistoryViewModel
internal constructor(
    history: Flow<SearchHistory>,
    private val logFailure: (Exception) -> Unit,
    private val updateHistory: suspend ((SearchHistory) -> SearchHistory) -> Unit,
) : ViewModel() {
    @Inject
    constructor(
        store: SearchHistoryStore
    ) : this(
        store.history,
        { error -> AppLogger.app { "search.history.failed type=${error.javaClass.simpleName}" } },
        store::update,
    )

    private val _state = MutableStateFlow(SearchHistoryUiState())
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            var retryDelay = 1.seconds
            history
                .retryWhen { error, _ ->
                    if (error is CancellationException || error !is Exception) throw error
                    if (!_state.value.readError) logFailure(error)
                    _state.update { it.copy(readError = true) }
                    delay(retryDelay)
                    retryDelay = (retryDelay * 2).coerceAtMost(1.minutes)
                    true
                }
                .collect { value ->
                    retryDelay = 1.seconds
                    _state.update { it.copy(history = value, readError = false) }
                }
        }
    }

    private fun editHistory(change: (SearchHistory) -> SearchHistory) {
        viewModelScope.launch {
            try {
                updateHistory(change)
                _state.update { it.copy(writeError = false) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                logFailure(error)
                _state.update { it.copy(writeError = true) }
            }
        }
    }

    fun setHistoryEnabled(enabled: Boolean) = editHistory { it.copy(enabled = enabled) }

    fun removeQuery(query: String) = editHistory { it.copy(queries = it.queries - query) }

    fun clearHistory() = editHistory { it.copy(queries = emptyList()) }

    fun record(query: String) = editHistory { it.record(query) }
}

package ru.landilf.memeorganizer.presentation.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.data.settings.SearchHistory
import ru.landilf.memeorganizer.data.settings.SearchHistoryStore

data class SearchHistoryUiState(
    val history: SearchHistory? = null,
    val historyError: Boolean = false,
) {
    fun recentQueries(query: String): List<String> =
        if (query.isBlank()) history?.queries.orEmpty() else emptyList()
}

@HiltViewModel
class SearchHistoryViewModel @Inject constructor(private val store: SearchHistoryStore) :
    ViewModel() {
    private val _state = MutableStateFlow(SearchHistoryUiState())
    val state = _state.asStateFlow()

    init {
        historyOperation {
            store.history.collect { history -> _state.update { it.copy(history = history) } }
        }
    }

    private fun historyOperation(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AppLogger.app { "search.history.failed type=${error.javaClass.simpleName}" }
                _state.update { it.copy(historyError = true) }
            }
        }
    }

    private fun editHistory(change: (SearchHistory) -> SearchHistory) {
        historyOperation {
            store.update(change)
            _state.update { it.copy(historyError = false) }
        }
    }

    fun setHistoryEnabled(enabled: Boolean) = editHistory { it.copy(enabled = enabled) }

    fun removeQuery(query: String) = editHistory { it.copy(queries = it.queries - query) }

    fun clearHistory() = editHistory { it.copy(queries = emptyList()) }

    fun record(query: String) = editHistory { it.record(query) }
}

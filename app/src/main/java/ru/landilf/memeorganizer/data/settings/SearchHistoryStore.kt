package ru.landilf.memeorganizer.data.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import org.json.JSONArray

private val Context.searchHistory by preferencesDataStore("search_history")
private val enabledKey = booleanPreferencesKey("enabled")
private val queriesKey = stringPreferencesKey("queries")

data class SearchHistory(val enabled: Boolean = true, val queries: List<String> = emptyList()) {
    fun record(input: String): SearchHistory {
        val query = input.trim()
        if (!enabled || query.isEmpty()) return this
        val others = queries.filterNot { it.equals(query, ignoreCase = true) }
        return copy(queries = (listOf(query) + others).take(20))
    }
}

class SearchHistoryStore
@Inject
constructor(@param:ApplicationContext private val context: Context) {
    private fun decode(values: androidx.datastore.preferences.core.Preferences): SearchHistory {
        val array = JSONArray(values[queriesKey] ?: "[]")
        return SearchHistory(
            values[enabledKey] ?: true,
            List(array.length()) { array.getString(it) },
        )
    }

    val history = context.searchHistory.data.map(::decode).flowOn(Dispatchers.IO)

    suspend fun update(change: (SearchHistory) -> SearchHistory) {
        context.searchHistory.edit { values ->
            val previous = decode(values)
            val next = change(previous)
            if (next != previous) {
                values[enabledKey] = next.enabled
                if (next.queries.isEmpty()) values.remove(queriesKey)
                else values[queriesKey] = JSONArray(next.queries).toString()
            }
        }
    }
}

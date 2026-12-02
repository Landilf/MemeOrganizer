package ru.landilf.memeorganizer.data.search

import java.util.Locale

internal data class ExpandedSearchQuery(
    val value: String,
    val version: String
)

internal object SearchQueryExpansion {
    const val VERSION = "laughter-v2"
    private val canonicalLaughterTerms = listOf("смех", "хахаха", "hahaha")
    private val cyrillicLaughter = Regex("^(?:а?ха)+$", RegexOption.IGNORE_CASE)
    private val latinLaughter = Regex("^(?:a?ha)+$", RegexOption.IGNORE_CASE)

    fun expand(query: String): ExpandedSearchQuery {
        val normalizedQuery = query.trim().lowercase(Locale.ROOT)
        val tokens = SimpleBm25.tokenize(normalizedQuery)
        val containsLaughter = tokens.any { token ->
            cyrillicLaughter.matches(token) || latinLaughter.matches(token)
        }
        if (!containsLaughter) return ExpandedSearchQuery(normalizedQuery, VERSION)

        val additions = canonicalLaughterTerms.filterNot(tokens::contains)
        return ExpandedSearchQuery(
            value = (listOf(normalizedQuery) + additions).joinToString(" "),
            version = VERSION
        )
    }
}

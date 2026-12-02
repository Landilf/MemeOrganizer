package ru.landilf.memeorganizer.data.search

import java.util.Locale

internal object LexicalFallback {
    private val wordPattern = Regex("[\\p{L}\\p{N}_]+")
    private val cyrillic = Regex("[\\p{IsCyrillic}]")
    private val latin = Regex("[\\p{IsLatin}]")
    private val ocrLookalikes = mapOf(
        'a' to 'а', 'b' to 'в', 'c' to 'с', 'e' to 'е', 'h' to 'н', 'k' to 'к',
        'm' to 'м', 'o' to 'о', 'p' to 'р', 't' to 'т', 'x' to 'х', 'y' to 'у'
    )
    private data class Word(val text: String, val start: Int, val end: Int)

    fun isSymbolQuery(query: String): Boolean {
        val trimmed = query.trim()
        return trimmed.isNotEmpty() && trimmed.codePoints().noneMatch { Character.isLetterOrDigit(it) }
    }

    fun symbolMatch(query: String, document: String): Boolean {
        if (!isSymbolQuery(query)) return false
        val symbol = query.trim()
        val pair = when (symbol) {
            "(", ")" -> "()"
            "[", "]" -> "[]"
            "{", "}" -> "{}"
            "<", ">" -> "<>"
            else -> null
        }
        return if (pair != null) document.any { it in pair }
        else document.contains(symbol, ignoreCase = true)
    }

    fun prefixMatch(query: String, document: String): Boolean {
        val queryTokens = SimpleBm25.tokenize(query)
        if (queryTokens.isEmpty()) return false
        val documentTokens = SimpleBm25.tokenize(document)
        var partial = false
        val allMatch = queryTokens.all { queryToken ->
            if (queryToken in documentTokens) true else {
                val found = queryToken.length >= 3 && documentTokens.any { it.startsWith(queryToken) }
                partial = partial || found
                found
            }
        }
        return allMatch && partial
    }

    fun fuzzyMatch(query: String, document: String): Boolean {
        val queryTokens = SimpleBm25.tokenize(query)
        if (queryTokens.isEmpty()) return false
        val documentTokens = SimpleBm25.tokenize(document)
        var fuzzy = false
        val allMatch = queryTokens.all { token ->
            if (token in documentTokens) true else {
                val found = token.length >= 4 && documentTokens.any { withinOneEdit(token, it) }
                fuzzy = fuzzy || found
                found || (token.length >= 3 && documentTokens.any { it.startsWith(token) })
            }
        }
        return allMatch && fuzzy
    }

    /** Matches complete adjacent words while allowing a space to be added or removed. */
    fun spacingMatch(query: String, document: String): Boolean {
        val queryText = query.lowercase(Locale.ROOT)
        val documentText = document.lowercase(Locale.ROOT)
        fun words(text: String) = wordPattern.findAll(text).map {
            Word(it.value, it.range.first, it.range.last + 1)
        }.toList()
        val queryWords = words(queryText)
        if (queryWords.isEmpty() || queryWords.size > 32) return false
        val documentWords = words(documentText)

        fun group(words: List<Word>, text: String, start: Int, count: Int): String? {
            if (start + count > words.size) return null
            for (index in start until start + count - 1) {
                if (!text.substring(words[index].end, words[index + 1].start)
                        .all { it.isWhitespace() && it != '\n' && it != '\r' }) return null
            }
            return (start until start + count).joinToString("") { words[it].text }
        }

        fun matches(queryIndex: Int, documentIndex: Int, changed: Boolean): Boolean {
            if (queryIndex == queryWords.size) return changed
            if (documentIndex >= documentWords.size) return false
            for (queryCount in 1..minOf(3, queryWords.size - queryIndex)) {
                val queryGroup = group(queryWords, queryText, queryIndex, queryCount) ?: continue
                for (documentCount in 1..minOf(3, documentWords.size - documentIndex)) {
                    val altered = queryCount != documentCount
                    if (!altered && queryCount != 1) continue
                    if (altered && queryGroup.length < 5) continue
                    val documentGroup = group(documentWords, documentText, documentIndex, documentCount) ?: continue
                    if (queryGroup == documentGroup && matches(
                            queryIndex + queryCount, documentIndex + documentCount, changed || altered
                        )) return true
                }
            }
            return false
        }
        return documentWords.indices.any { matches(0, it, false) }
    }

    /** Restrict script repair to mixed-script OCR and Cyrillic queries to avoid rewriting ordinary English. */
    fun mixedScriptOcrMatch(query: String, ocrText: String): Boolean {
        if (!cyrillic.containsMatchIn(query) || latin.containsMatchIn(query) ||
            !cyrillic.containsMatchIn(ocrText) || !latin.containsMatchIn(ocrText)) return false
        val normalizedQuery = query.lowercase(Locale.ROOT)
        val words = wordPattern.findAll(normalizedQuery).map { it.value }.toList()
        if (words.isEmpty() || words.sumOf { it.length } < 5) return false
        val normalizedOcr = ocrText.lowercase(Locale.ROOT).map { ocrLookalikes[it] ?: it }.joinToString("")
        val documentWords = wordPattern.findAll(normalizedOcr).map { it.value }.toList()
        val exact = documentWords.windowed(words.size).any { it == words }
        return exact || spacingMatch(normalizedQuery, normalizedOcr)
    }

    private fun withinOneEdit(first: String, second: String): Boolean {
        if (kotlin.math.abs(first.length - second.length) > 1) return false
        var left = 0
        var right = 0
        var edits = 0
        while (left < first.length && right < second.length) {
            if (first[left] == second[right]) {
                left++
                right++
            } else {
                if (++edits > 1) return false
                if (first.length >= second.length) left++
                if (second.length >= first.length) right++
            }
        }
        if (left < first.length || right < second.length) edits++
        return edits == 1
    }
}

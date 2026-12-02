package ru.landilf.memeorganizer.data.search

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LexicalFallbackTest {
    @Test
    fun `prefix fallback requires all meaningful words and at least one prefix`() {
        assertTrue(LexicalFallback.prefixMatch("господи пожалуйст", "Господи пожалуйста помоги"))
        assertFalse(LexicalFallback.prefixMatch("господи пожалуйст", "пожалуйста помоги"))
        assertFalse(LexicalFallback.prefixMatch("господи пожалуйста", "господи пожалуйста"))
        assertFalse(LexicalFallback.prefixMatch("по", "пожалуйста"))
        assertFalse(LexicalFallback.prefixMatch("росподи", "господи"))
    }

    @Test
    fun `symbol queries match literal sequences including emoji`() {
        assertTrue(LexicalFallback.isSymbolQuery("🙂"))
        assertTrue(LexicalFallback.symbolMatch(":)", "хорошо :)"))
        assertTrue(LexicalFallback.symbolMatch(")))", "ну да )))"))
        assertFalse(LexicalFallback.symbolMatch(")))", "ну да )"))
        assertFalse(LexicalFallback.isSymbolQuery("XD"))
        assertFalse(LexicalFallback.isSymbolQuery("🙂 кот"))
        assertFalse(LexicalFallback.isSymbolQuery("  "))
    }

    @Test
    fun `single parentheses match either direction without changing emoticons`() {
        assertTrue(LexicalFallback.symbolMatch(")", "("))
        assertTrue(LexicalFallback.symbolMatch("(", ")"))
        assertFalse(LexicalFallback.symbolMatch(":)", ":("))
        assertFalse(LexicalFallback.symbolMatch("))", "(("))
        assertFalse(LexicalFallback.symbolMatch(")", "текст без скобок"))
    }

    @Test
    fun `other bracket pairs match only within their own pair`() {
        listOf("[]", "{}", "<>").forEach { pair ->
            assertTrue(LexicalFallback.symbolMatch(pair[0].toString(), pair[1].toString()))
            assertTrue(LexicalFallback.symbolMatch(pair[1].toString(), pair[0].toString()))
            assertFalse(LexicalFallback.symbolMatch(pair[0].toString(), "("))
            assertFalse(LexicalFallback.symbolMatch(pair, pair.reversed()))
        }
    }

    @Test
    fun `fallback reasons can independently admit candidates`() {
        val prefix = SearchRelevance.evaluate("пожалуйст", "", 10, 0f, 0f, prefixMatch = true)
        val symbol = SearchRelevance.evaluate(":)", "", 10, 0f, 0f, symbolMatch = true)
        assertTrue(prefix.passed && prefix.passedByPrefix)
        assertTrue(symbol.passed && symbol.passedBySymbol)
    }

    @Test
    fun `fuzzy search allows one insertion deletion or substitution per word`() {
        assertTrue(LexicalFallback.fuzzyMatch("господи", "росподи"))
        assertTrue(LexicalFallback.fuzzyMatch("господи", "господ"))
        assertTrue(LexicalFallback.fuzzyMatch("господ", "господи"))
        assertTrue(LexicalFallback.fuzzyMatch("господи пожалуйст", "росподи пожалуйста"))
        assertFalse(LexicalFallback.fuzzyMatch("господи", "ростоки"))
        assertFalse(LexicalFallback.fuzzyMatch("кот", "код"))
        assertFalse(LexicalFallback.fuzzyMatch("господи пожалуйста", "росподи помоги"))
        assertFalse(LexicalFallback.fuzzyMatch("господи", "господи"))
    }

    @Test
    fun `matches added or missing spaces in both directions`() {
        assertTrue(LexicalFallback.spacingMatch("насрано", "ну тут нас рано опять"))
        assertTrue(LexicalFallback.spacingMatch("нас рано", "ну тут насрано опять"))
        assertTrue(LexicalFallback.spacingMatch("это насрано тут", "это нас рано тут"))
        assertTrue(LexicalFallback.spacingMatch("на с рано", "насрано"))
        assertFalse(LexicalFallback.spacingMatch("насрано", "нас.рано"))
        assertFalse(LexicalFallback.spacingMatch("насрано", "нас\nрано"))
        assertFalse(LexicalFallback.spacingMatch("нас рано", "насранок"))
        assertFalse(LexicalFallback.spacingMatch("нас рано", "нас рано"))
        assertFalse(LexicalFallback.spacingMatch("к от", "кот"))
    }

    @Test
    fun `matches mixed script OCR with or without a space`() {
        val ocr = "HАС PAНO"
        assertTrue(LexicalFallback.mixedScriptOcrMatch("насрано", ocr))
        assertTrue(LexicalFallback.mixedScriptOcrMatch("нас рано", ocr))
        assertFalse(LexicalFallback.mixedScriptOcrMatch("насрано", "HAC PAHO"))
        assertFalse(LexicalFallback.mixedScriptOcrMatch("HAC PAHO", ocr))
        assertFalse(LexicalFallback.mixedScriptOcrMatch("насрано", "HАС PАНИ"))
        assertFalse(LexicalFallback.mixedScriptOcrMatch("мир", "MИP"))
    }
}

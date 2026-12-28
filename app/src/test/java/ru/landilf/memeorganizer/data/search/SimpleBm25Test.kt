package ru.landilf.memeorganizer.data.search

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SimpleBm25Test {
    @Test
    fun tokenizesMixedScriptsAndDropsSingleCharacters() {
        assertEquals(
            listOf("ёж", "cat_42", "2026", "你好"),
            SimpleBm25.tokenize(" ЁЖ—Cat_42! я 7 / 2026 你好"),
        )
    }

    @Test
    fun preservesDocumentPositionsEvenWithoutSearchableWords() {
        assertEquals(0, SimpleBm25(emptyList()).scores("кот").size)
        assertArrayEquals(FloatArray(3), SimpleBm25(listOf("", "я", "!?")).scores("кот"), 0f)
        val index = SimpleBm25(listOf("", "Кот!", "пёс"))
        assertArrayEquals(floatArrayOf(0f, 0.80067694f, 0f), index.scores("КОТ"), 0.00001f)
        assertArrayEquals(FloatArray(3), index.scores("я !"), 0f)
    }

    @Test
    fun repeatedMatchesHelpButLongUnrelatedTextReducesTheScore() {
        val scores = SimpleBm25(listOf("кот кот", "кот дом", "кот дом сад", "дом")).scores("кот")
        assertTrue(scores[0] > scores[1])
        assertTrue(scores[1] > scores[2])
        assertTrue(scores[2] > scores[3])
        assertEquals(0f, scores[3], 0f)
    }

    @Test
    fun rareTermsOutweighCommonTermsInEqualLengthDocuments() {
        val index = SimpleBm25(listOf("кот", "кот", "манул"))
        val scores = index.scores("кот манул")
        assertEquals(scores[0], scores[1], 0f)
        assertTrue(scores[2] > scores[0])
    }
}

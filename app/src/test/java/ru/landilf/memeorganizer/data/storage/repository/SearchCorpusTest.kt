package ru.landilf.memeorganizer.data.storage.repository

import org.junit.Assert.*
import org.junit.Test
import ru.landilf.memeorganizer.data.search.EmbeddingCodec
import ru.landilf.memeorganizer.data.search.LexicalFallback
import ru.landilf.memeorganizer.data.search.SimpleBm25
import ru.landilf.memeorganizer.data.storage.dao.SearchDocumentRow
import ru.landilf.memeorganizer.data.storage.entities.search.ExtractedTextChunkEntity

class SearchCorpusTest {
    private val document = SearchDocument(SearchDocumentRow(1, "Кот", "рыжий"), emptyList())

    @Test
    fun repeatedQueriesReuseVectorsAndMatchFreshTokenization() {
        val vector = floatArrayOf(0.5f, -0.75f)
        val item = IndexedDocument(document, EmbeddingCodec.encode(vector), 2)
        val corpus = SearchCorpus(listOf(item))
        assertArrayEquals(vector, item.vector, 0f)
        assertSame(item.vector, item.vector)
        for (query in listOf("кот", "рыжий", "Кот", "пёс")) {
            val expected = SimpleBm25(listOf("Кот\nрыжий")).scores(query)
            assertArrayEquals(expected, corpus.bm25.scores(query), 0f)
        }
    }

    @Test
    fun preparationDoesNotDecodeVectorsForSymbolSearch() {
        val corpus = SearchCorpus(listOf(IndexedDocument(document, byteArrayOf(), 384)))
        assertEquals("Кот\nрыжий", corpus.texts.single())
        assertFalse(corpus.fitsBudget(384, 1024))
        assertTrue(corpus.fitsBudget(384, 1024 * 1024))
        assertThrows(IllegalArgumentException::class.java) { corpus.indexed.single().vector }
    }

    @Test
    fun isolatedOcrParenthesisNeedsNoVector() {
        val chunk = ExtractedTextChunkEntity(0, 1, "ocr", null, ")", "v1", 1)
        val row = SearchDocument(SearchDocumentRow(1, "", ""), listOf(chunk))
        assertTrue(row.hasOcr("v1"))
        assertFalse(row.hasOcr("v2"))
        assertFalse(row.copy(extractedChunks = listOf(chunk.copy(source = "asr"))).hasOcr("v1"))
        val corpus = SearchCorpus(listOf(IndexedDocument(row, null, 384)))
        assertTrue(LexicalFallback.symbolMatch(")", corpus.texts.single()))
        assertFalse(LexicalFallback.symbolMatch("))", corpus.texts.single()))
    }
}

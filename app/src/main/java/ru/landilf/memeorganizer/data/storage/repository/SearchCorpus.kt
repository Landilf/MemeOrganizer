package ru.landilf.memeorganizer.data.storage.repository

import ru.landilf.memeorganizer.data.search.EmbeddingCodec
import ru.landilf.memeorganizer.data.search.SimpleBm25

internal class IndexedDocument(val document: SearchDocument, bytes: ByteArray?, dimension: Int) {
    // Symbol queries never require a valid dense vector. Lazy releases its byte array after
    // decoding.
    val vector by lazy { EmbeddingCodec.decode(requireNotNull(bytes), dimension) }
}

internal class SearchCorpus(val indexed: List<IndexedDocument>) {
    val texts = indexed.map { documentText(it.document) }
    val bm25 = SimpleBm25(texts)

    // Bound retention, including a conservative allowance for tokens and frequency map entries.
    fun fitsBudget(dimension: Int, budget: Long): Boolean {
        var estimate = 0L
        for (i in indexed.indices) {
            val document = indexed[i].document
            estimate +=
                512L +
                    dimension * 4L +
                    texts[i].length * 6L +
                    document.extractedChunks.size * 256L +
                    bm25.tokens[i].size * 160L
            if (estimate > budget) return false
        }
        return true
    }
}

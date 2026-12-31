package ru.landilf.memeorganizer.data.storage.repository

import ru.landilf.memeorganizer.data.ml.TextModelPackage
import ru.landilf.memeorganizer.data.storage.dao.ExtractedTextChunkDao
import ru.landilf.memeorganizer.data.storage.dao.TextEmbeddingDao
import ru.landilf.memeorganizer.data.storage.entities.search.ExtractedTextChunkEntity

internal class SearchCorpusLoader(
    private val embeddingDao: TextEmbeddingDao,
    private val extractedTextChunkDao: ExtractedTextChunkDao,
) {
    suspend fun load(modelPackage: TextModelPackage, symbolQuery: Boolean): List<IndexedDocument> {
        val documents = searchDocuments()
        return if (symbolQuery) {
            // OCR can commit before the worker gets a chance to write the dense vector.
            val ids = embeddingDao.idsByModel(modelPackage.modelSha256).toHashSet()
            documents.mapNotNull { document ->
                if (document.memeId in ids || document.hasOcr(modelPackage.releaseTag)) {
                    IndexedDocument(document, null, modelPackage.dimension)
                } else null
            }
        } else {
            val embeddings =
                embeddingDao.getByModel(modelPackage.modelSha256).associateBy { it.memeId }
            documents.mapNotNull { document ->
                embeddings[document.memeId]?.let {
                    IndexedDocument(document, it.embedding, modelPackage.dimension)
                }
            }
        }
    }

    suspend fun searchDocuments(): List<SearchDocument> {
        val extractedByMeme =
            extractedTextChunkDao.getAll().groupBy(ExtractedTextChunkEntity::memeId)
        return embeddingDao.searchDocuments().map { document ->
            SearchDocument(document, extractedByMeme[document.memeId].orEmpty())
        }
    }
}

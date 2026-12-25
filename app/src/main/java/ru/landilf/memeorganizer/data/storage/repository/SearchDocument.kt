package ru.landilf.memeorganizer.data.storage.repository

import ru.landilf.memeorganizer.data.storage.dao.SearchDocumentRow
import ru.landilf.memeorganizer.data.storage.entities.search.ExtractedTextChunkEntity

internal data class SearchDocument(
    val row: SearchDocumentRow,
    val extractedChunks: List<ExtractedTextChunkEntity>,
) {
    val memeId: Long
        get() = row.memeId

    val description: String
        get() = row.description

    val tags: String
        get() = row.tags
}

internal fun documentText(document: SearchDocument): String =
    buildList {
            add(document.row.description.trim())
            add(document.row.tags.replace('\u001f', ' ').trim())
            addAll(document.extractedChunks.map(ExtractedTextChunkEntity::text).map(String::trim))
        }
        .filter(String::isNotBlank)
        .joinToString("\n")

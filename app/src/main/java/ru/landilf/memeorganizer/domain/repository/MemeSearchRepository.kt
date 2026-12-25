package ru.landilf.memeorganizer.domain.repository

import ru.landilf.memeorganizer.domain.model.ml.IndexingProfile
import ru.landilf.memeorganizer.domain.model.search.MemeSearchResult
import ru.landilf.memeorganizer.domain.model.search.SearchPreparation

interface MemeSearchRepository {
    /** Checks whether the text-search model is available without starting foreground indexing. */
    suspend fun prepare(): SearchPreparation

    /** Keeps the query encoder ready until the visible search screen is cancelled. */
    suspend fun keepEncoderReady()

    /** Rebuilds every text embedding using the currently installed model. */
    suspend fun reindexAll(): SearchPreparation

    suspend fun indexMeme(memeId: Long, profile: IndexingProfile? = null)

    suspend fun search(query: String): List<MemeSearchResult>
}

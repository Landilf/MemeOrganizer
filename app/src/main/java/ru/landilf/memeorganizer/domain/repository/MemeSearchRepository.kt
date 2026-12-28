package ru.landilf.memeorganizer.domain.repository

import kotlinx.coroutines.flow.Flow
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

    /** True when unfinished files can be processed manually and the queue is idle. */
    fun observeNeedsProcessing(): Flow<Boolean>

    suspend fun search(query: String): List<MemeSearchResult>
}

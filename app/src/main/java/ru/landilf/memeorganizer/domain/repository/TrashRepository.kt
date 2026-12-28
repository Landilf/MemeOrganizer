package ru.landilf.memeorganizer.domain.repository

import kotlinx.coroutines.flow.Flow
import ru.landilf.memeorganizer.domain.model.importing.MediaItem
import ru.landilf.memeorganizer.domain.model.meme.Meme

internal interface TrashRepository {
    fun observeTrash(): Flow<List<MediaItem>>

    suspend fun getTrashed(id: Long): Meme?

    suspend fun restore(ids: Set<Long>)

    suspend fun purge(ids: Set<Long>)
}

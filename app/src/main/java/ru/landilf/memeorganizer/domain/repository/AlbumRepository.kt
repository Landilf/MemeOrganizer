package ru.landilf.memeorganizer.domain.repository

import kotlinx.coroutines.flow.Flow
import ru.landilf.memeorganizer.domain.model.album.Album
import ru.landilf.memeorganizer.domain.model.meme.Meme

interface AlbumRepository {
    fun observeAlbums(): Flow<List<Album>>

    fun observeMemes(albumId: Long): Flow<List<Meme>>

    suspend fun create(
        name: String,
        memeIds: Set<Long> = emptySet(),
        hideFromHome: Boolean = false,
    ): Boolean

    suspend fun edit(albumId: Long, name: String, hideFromHome: Boolean): Boolean

    fun observeMemeIds(albumIds: Set<Long>): Flow<Map<Long, List<Long>>>

    suspend fun delete(albumIds: Set<Long>)

    suspend fun addMemes(albumId: Long, memeIds: Set<Long>)

    suspend fun removeMemes(albumId: Long, memeIds: Set<Long>)
}

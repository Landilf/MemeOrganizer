package ru.landilf.memeorganizer.data.storage.repository

import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import ru.landilf.memeorganizer.data.storage.dao.AlbumDao
import ru.landilf.memeorganizer.data.storage.entities.album.AlbumEntity
import ru.landilf.memeorganizer.data.storage.mappers.album.AlbumStorageMapper
import ru.landilf.memeorganizer.data.storage.mappers.meme.MemeStorageMapper
import ru.landilf.memeorganizer.domain.model.album.AlbumNameRules
import ru.landilf.memeorganizer.domain.repository.AlbumRepository

class AlbumRepositoryImpl
@Inject
constructor(
    private val albumDao: AlbumDao,
    private val mapper: AlbumStorageMapper,
    private val memeMapper: MemeStorageMapper,
) : AlbumRepository {
    override fun observeAlbums() =
        albumDao.observeAlbums().map { albums ->
            albums.map { album ->
                mapper
                    .toDomain(album.album)
                    .copy(coverMemeId = album.coverMemeId, itemCount = album.itemCount)
            }
        }

    override suspend fun create(name: String, memeIds: Set<Long>, hideFromHome: Boolean): Boolean =
        albumDao.insertWithMemes(
            AlbumEntity(
                name = name,
                normalizedName = AlbumNameRules.normalize(name),
                createdAtMillis = System.currentTimeMillis(),
                hideFromHome = hideFromHome,
            ),
            memeIds,
        )

    override fun observeMemes(albumId: Long) =
        albumDao.observeMemes(albumId).map { memes -> memes.map(memeMapper::toDomain) }

    override suspend fun edit(albumId: Long, name: String, hideFromHome: Boolean): Boolean =
        albumDao.edit(
            hideFromHome = hideFromHome,
            albumId = albumId,
            name = name,
            normalizedName = AlbumNameRules.normalize(name),
        ) > 0

    override fun observeMemeIds(albumIds: Set<Long>) =
        if (albumIds.isEmpty()) flowOf(emptyMap<Long, List<Long>>())
        else
            combine(albumIds.chunked(500).map(albumDao::observeMemeIds)) { batches ->
                    batches.asSequence().flatten().groupBy({ it.albumId }, { it.memeId })
                }
                .flowOn(Dispatchers.Default)

    override suspend fun delete(albumIds: Set<Long>) {
        albumDao.deleteAlbums(albumIds)
    }

    override suspend fun addMemes(albumId: Long, memeIds: Set<Long>) {
        albumDao.addMemes(albumId, memeIds)
    }

    override suspend fun removeMemes(albumId: Long, memeIds: Set<Long>) {
        if (memeIds.isEmpty()) return
        albumDao.deleteMemeLinks(albumId, memeIds)
    }
}

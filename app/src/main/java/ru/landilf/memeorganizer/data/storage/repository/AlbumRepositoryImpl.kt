package ru.landilf.memeorganizer.data.storage.repository

import javax.inject.Inject
import kotlinx.coroutines.flow.map
import ru.landilf.memeorganizer.data.storage.dao.AlbumDao
import ru.landilf.memeorganizer.data.storage.entities.album.AlbumEntity
import ru.landilf.memeorganizer.data.storage.entities.album.AlbumMemeEntity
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
                mapper.toDomain(album.album).copy(coverMemeId = album.coverMemeId)
            }
        }

    override suspend fun create(name: String): Boolean =
        albumDao.insert(
            AlbumEntity(
                name = name,
                normalizedName = AlbumNameRules.normalize(name),
                createdAtMillis = System.currentTimeMillis(),
            )
        ) != -1L

    override fun observeMemes(albumId: Long) =
        albumDao.observeMemes(albumId).map { memes -> memes.map(memeMapper::toDomain) }

    override suspend fun rename(albumId: Long, name: String): Boolean =
        albumDao.rename(
            albumId = albumId,
            name = name,
            normalizedName = AlbumNameRules.normalize(name),
        ) > 0

    override suspend fun delete(albumId: Long) {
        albumDao.delete(albumId)
    }

    override suspend fun addMemes(albumId: Long, memeIds: Set<Long>) {
        if (memeIds.isEmpty()) return
        albumDao.insertMemeLinks(memeIds.map { memeId -> AlbumMemeEntity(albumId, memeId) })
    }

    override suspend fun removeMemes(albumId: Long, memeIds: Set<Long>) {
        if (memeIds.isEmpty()) return
        albumDao.deleteMemeLinks(albumId, memeIds)
    }
}

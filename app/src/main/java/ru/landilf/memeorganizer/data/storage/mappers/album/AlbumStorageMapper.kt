package ru.landilf.memeorganizer.data.storage.mappers.album

import java.time.Instant
import javax.inject.Inject
import ru.landilf.memeorganizer.data.storage.entities.album.AlbumEntity
import ru.landilf.memeorganizer.domain.model.album.Album

class AlbumStorageMapper @Inject constructor() {
    fun toDomain(entity: AlbumEntity) =
        Album(
            id = entity.id,
            hideFromHome = entity.hideFromHome,
            name = entity.name,
            createdAt = Instant.ofEpochMilli(entity.createdAtMillis),
        )
}

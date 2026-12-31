package ru.landilf.memeorganizer.data.storage.mappers.meme

import java.time.Instant
import javax.inject.Inject
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeEntity
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.model.meme.MemeMediaType

class MemeStorageMapper @Inject constructor() {
    fun toDomain(entity: MemeEntity, hiddenFromHome: Boolean = false): Meme =
        Meme(
            id = entity.id,
            hiddenFromHome = hiddenFromHome,
            fileName = entity.fileName,
            mediaType = MemeMediaType.valueOf(entity.mediaType),
            mimeType = entity.mimeType,
            addedAt = Instant.ofEpochMilli(entity.addedAtMillis),
            contentHash = entity.contentHash,
            storedFileName = entity.storedFileName,
            isFavorite = entity.isFavorite,
            lastUsedAt = entity.lastUsedAtMillis?.let(Instant::ofEpochMilli),
            usageCount = entity.usageCount,
        )
}

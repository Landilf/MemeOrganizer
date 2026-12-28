package ru.landilf.memeorganizer.domain.usecase.album

import javax.inject.Inject
import ru.landilf.memeorganizer.domain.repository.AlbumRepository

class RemoveMemesFromAlbumUseCase @Inject constructor(private val repository: AlbumRepository) {
    suspend operator fun invoke(albumId: Long, memeIds: Set<Long>) {
        repository.removeMemes(albumId, memeIds)
    }
}

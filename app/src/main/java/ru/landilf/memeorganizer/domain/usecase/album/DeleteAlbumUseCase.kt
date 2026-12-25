package ru.landilf.memeorganizer.domain.usecase.album

import javax.inject.Inject
import ru.landilf.memeorganizer.domain.repository.AlbumRepository

class DeleteAlbumUseCase @Inject constructor(private val repository: AlbumRepository) {
    suspend operator fun invoke(albumId: Long) {
        repository.delete(albumId)
    }
}

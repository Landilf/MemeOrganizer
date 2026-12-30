package ru.landilf.memeorganizer.domain.usecase.album

import javax.inject.Inject
import ru.landilf.memeorganizer.domain.model.album.AlbumNameRules
import ru.landilf.memeorganizer.domain.repository.AlbumRepository

class EditAlbumUseCase @Inject constructor(private val repository: AlbumRepository) {
    suspend operator fun invoke(albumId: Long, name: String, hideFromHome: Boolean): Boolean {
        val trimmedName = name.trim()
        AlbumNameRules.validate(trimmedName)
        return repository.edit(albumId, trimmedName, hideFromHome)
    }
}

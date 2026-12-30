package ru.landilf.memeorganizer.domain.usecase.album

import javax.inject.Inject
import ru.landilf.memeorganizer.domain.model.album.AlbumNameRules
import ru.landilf.memeorganizer.domain.repository.AlbumRepository

class CreateAlbumUseCase @Inject constructor(private val repository: AlbumRepository) {
    suspend operator fun invoke(
        name: String,
        memeIds: Set<Long> = emptySet(),
        hideFromHome: Boolean = false,
    ): Boolean {
        val trimmedName = name.trim()
        AlbumNameRules.validate(trimmedName)
        return repository.create(trimmedName, memeIds, hideFromHome)
    }
}

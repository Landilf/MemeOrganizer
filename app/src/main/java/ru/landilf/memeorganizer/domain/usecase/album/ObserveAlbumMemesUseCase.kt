package ru.landilf.memeorganizer.domain.usecase.album

import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.repository.AlbumRepository

class ObserveAlbumMemesUseCase @Inject constructor(private val repository: AlbumRepository) {
    fun idsByAlbum(albumIds: Set<Long>): Flow<Map<Long, List<Long>>> =
        repository.observeMemeIds(albumIds)

    operator fun invoke(albumId: Long): Flow<List<Meme>> = repository.observeMemes(albumId)
}

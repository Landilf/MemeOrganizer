package ru.landilf.memeorganizer.domain.usecase.meme

import javax.inject.Inject
import ru.landilf.memeorganizer.domain.repository.MemeDetailsRepository

class MarkMemeUsedUseCase @Inject constructor(private val repository: MemeDetailsRepository) {
    suspend operator fun invoke(memeId: Long) {
        repository.markUsed(memeId)
    }
}

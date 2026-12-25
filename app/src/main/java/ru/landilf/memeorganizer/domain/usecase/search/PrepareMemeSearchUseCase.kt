package ru.landilf.memeorganizer.domain.usecase.search

import ru.landilf.memeorganizer.domain.repository.MemeSearchRepository
import javax.inject.Inject

class PrepareMemeSearchUseCase @Inject constructor(private val repository: MemeSearchRepository) {
    suspend fun keepEncoderReady() = repository.keepEncoderReady()

    suspend operator fun invoke() = repository.prepare()
}

package ru.landilf.memeorganizer.domain.usecase.search

import javax.inject.Inject
import ru.landilf.memeorganizer.domain.repository.MemeSearchRepository

class PrepareMemeSearchUseCase @Inject constructor(private val repository: MemeSearchRepository) {
    suspend fun keepEncoderReady() = repository.keepEncoderReady()

    suspend operator fun invoke() = repository.prepare()
}

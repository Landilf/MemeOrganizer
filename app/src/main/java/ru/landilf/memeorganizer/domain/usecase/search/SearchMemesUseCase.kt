package ru.landilf.memeorganizer.domain.usecase.search

import javax.inject.Inject
import ru.landilf.memeorganizer.domain.repository.MemeSearchRepository

class SearchMemesUseCase @Inject constructor(private val repository: MemeSearchRepository) {
    suspend operator fun invoke(query: String) = repository.search(query)
}

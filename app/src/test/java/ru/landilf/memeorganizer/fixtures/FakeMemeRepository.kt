package ru.landilf.memeorganizer.fixtures

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import ru.landilf.memeorganizer.domain.model.importing.ImportResult
import ru.landilf.memeorganizer.domain.model.importing.ImportSource
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.repository.MemeRepository

internal class FakeMemeRepository(
    private val library: Flow<List<Meme>> = flowOf(emptyList()),
    private val onImport: suspend (ImportSource) -> ImportResult = { error("Unexpected import") },
) : MemeRepository {
    override fun observeMemes() = library

    override suspend fun importMeme(source: ImportSource) = onImport(source)
}

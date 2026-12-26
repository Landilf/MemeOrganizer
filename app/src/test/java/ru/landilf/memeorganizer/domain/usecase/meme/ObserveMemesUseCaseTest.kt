package ru.landilf.memeorganizer.domain.usecase.meme

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.fixtures.FakeMemeRepository
import ru.landilf.memeorganizer.fixtures.imageMeme

@OptIn(ExperimentalCoroutinesApi::class)
class ObserveMemesUseCaseTest {
    @Test
    fun `observes initial library and subsequent changes`() = runTest {
        val meme = imageMeme()
        val library = MutableStateFlow<List<Meme>>(emptyList())
        val repository = FakeMemeRepository(library)
        val observed = mutableListOf<List<Meme>>()
        val job = launch { ObserveMemesUseCase(repository)().take(2).toList(observed) }

        runCurrent()
        library.value = listOf(meme)
        job.join()

        assertEquals(listOf(emptyList<Meme>(), listOf(meme)), observed)
    }
}

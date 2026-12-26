package ru.landilf.memeorganizer.domain.usecase.meme

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import ru.landilf.memeorganizer.domain.model.importing.ImportFailure
import ru.landilf.memeorganizer.domain.model.importing.ImportResult
import ru.landilf.memeorganizer.domain.model.importing.ImportSource
import ru.landilf.memeorganizer.fixtures.FakeMemeRepository
import ru.landilf.memeorganizer.fixtures.imageMeme

class ImportMemesUseCaseTest {
    @Test
    fun waitsForRegistrationBeforeFirstSuccessAndRequestsOncePerBatch() = runTest {
        val registered = CompletableDeferred<Unit>()
        var requests = 0
        val imports = ImportMemesUseCase(FakeMemeRepository { ImportResult.Imported(imageMeme()) }) {
            requests++
            registered.await()
        }
        val completed = mutableListOf<Int>()
        val batch = imports(listOf(ImportSource("a"), ImportSource("b")))
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            batch.collect { completed += it.completed }
        }
        assertEquals(1, requests)
        assertEquals(listOf(0), completed)
        registered.complete(Unit)
        job.join()
        assertEquals(listOf(0, 1, 2), completed)
        assertEquals(1, requests)
        batch.toList()
        assertEquals(2, requests)
    }

    @Test
    fun duplicatesAndFailuresDoNotRequestBackup() = runTest {
        val repository = FakeMemeRepository {
            if (it.identifier == "a") ImportResult.Duplicate(imageMeme())
            else ImportResult.Failed(ImportFailure.SourceUnavailable)
        }
        val imports = ImportMemesUseCase(repository) { fail("Unexpected backup") }
        imports(listOf(ImportSource("a"), ImportSource("b"))).toList()
    }

    @Test
    fun backupWaitsUntilTheLastItemHasBeenHandled() = runTest {
        val imports = ImportMemesUseCase(FakeMemeRepository { ImportResult.Imported(imageMeme()) }, {})
        lateinit var waiter: Job
        imports(listOf(ImportSource("a"), ImportSource("b"))).collect { progress ->
            if (progress.completed == 1) {
                waiter = launch(start = CoroutineStart.UNDISPATCHED) { imports.awaitIdle() }
            }
            if (progress.completed > 0) assertEquals(false, waiter.isCompleted)
        }
        waiter.join()
        assertEquals(true, waiter.isCompleted)
    }

    @Test
    fun `reports progress and continues after a duplicate and an expected failure`() = runTest {
        val meme = imageMeme()
        val results =
            listOf(
                ImportResult.Imported(meme),
                ImportResult.Duplicate(meme),
                ImportResult.Failed(ImportFailure.SourceUnavailable),
            )
        val sources = (1..3).map { ImportSource("source-$it") }
        val received = mutableListOf<ImportSource>()
        val repository =
            FakeMemeRepository { source ->
                received.add(source)
                results[received.lastIndex]
            }

        val progress = ImportMemesUseCase(repository, {})(sources).toList()

        assertEquals(sources, received)
        assertEquals(listOf(0, 1, 2, 3), progress.map { it.completed })
        assertEquals(listOf(null) + results, progress.map { it.latestResult })
        assertEquals(listOf(null) + sources, progress.map { it.latestSource })
        assertEquals(listOf(3, 3, 3, 3), progress.map { it.total })
    }

    @Test
    fun `empty batch reports zero progress without importing`() = runTest {
        val repository = FakeMemeRepository()

        val progress = ImportMemesUseCase(repository, {})(emptyList()).toList()

        assertEquals(1, progress.size)
        assertEquals(0, progress.single().total)
        assertEquals(0, progress.single().completed)
    }

    @Test
    fun `cancellation stops the batch and is propagated`() = runTest {
        val sources = listOf(ImportSource("first"), ImportSource("second"))
        val received = mutableListOf<ImportSource>()
        val repository =
            FakeMemeRepository { source ->
                received.add(source)
                throw CancellationException("Import cancelled")
            }

        try {
            ImportMemesUseCase(repository, {})(sources).toList()
            fail("Expected cancellation")
        } catch (exception: CancellationException) {
            assertEquals("Import cancelled", exception.message)
        }

        assertEquals(listOf(sources.first()), received)
    }

    @Test
    fun `captures the selection before collection and restarts after early cancellation`() =
        runTest {
            val original = listOf(ImportSource("a"), ImportSource("b"))
            val selection = original.toMutableList()
            val received = mutableListOf<ImportSource>()
            val repository =
                FakeMemeRepository { source ->
                    received += source
                    ImportResult.Failed(ImportFailure.SourceUnavailable)
                }
            val batch = ImportMemesUseCase(repository, {})(selection)
            selection.clear()
            assertEquals(emptyList<ImportSource>(), received)
            batch.take(2).toList()
            assertEquals(original.take(1), received)
            assertEquals(listOf(0, 1, 2), batch.toList().map { it.completed })
            assertEquals(original.take(1) + original, received)
        }
}

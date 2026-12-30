package ru.landilf.memeorganizer.presentation.importing

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ru.landilf.memeorganizer.domain.model.importing.ImportFailure
import ru.landilf.memeorganizer.domain.model.importing.ImportResult
import ru.landilf.memeorganizer.domain.model.meme.MemeDetails
import ru.landilf.memeorganizer.domain.model.meme.TagSuggestion
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingRun
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingStatus
import ru.landilf.memeorganizer.domain.repository.MediaIndexingRepository
import ru.landilf.memeorganizer.domain.repository.MemeDetailsRepository
import ru.landilf.memeorganizer.domain.usecase.meme.ImportMemesUseCase
import ru.landilf.memeorganizer.domain.usecase.meme.SaveMemeDetailsUseCase
import ru.landilf.memeorganizer.fixtures.FakeMemeRepository
import ru.landilf.memeorganizer.fixtures.MainDispatcherRule
import ru.landilf.memeorganizer.fixtures.imageMeme

@OptIn(ExperimentalCoroutinesApi::class)
class ImportViewModelTest {
    @get:Rule val mainDispatcher = MainDispatcherRule()
    private val meme = imageMeme(id = 7, fileName = "cat.png")
    private val grantRequests = mutableListOf<Set<String>>()
    private val attempts = mutableListOf<String>()
    private var failQueue = false
    private var failDetails = false
    private val queued = mutableListOf<List<Long>>()
    private val saved = mutableMapOf<Long, MemeDetails>()
    private var importFile: (String) -> ImportResult = {
        ImportResult.Failed(ImportFailure.SourceUnavailable)
    }
    private val repository = FakeMemeRepository { source ->
        attempts.add(source.identifier)
        importFile(source.identifier)
    }
    private val detailsRepository =
        object : MemeDetailsRepository {
            override fun observeTags() = flowOf(emptyList<TagSuggestion>())

            override suspend fun load(memeId: Long) = saved[memeId] ?: MemeDetails("", emptyList())

            override suspend fun save(memeId: Long, details: MemeDetails) {
                check(!failDetails)
                saved[memeId] = details
            }

            override suspend fun setFavorite(memeId: Long, isFavorite: Boolean) = Unit

            override suspend fun markUsed(memeId: Long) = Unit

            override suspend fun delete(memeIds: Set<Long>, toTrash: Boolean) = Unit
        }
    private val mediaIndexingRepository =
        object : MediaIndexingRepository {
            override suspend fun enqueue(memeId: Long) = Unit

            override suspend fun enqueueAll(memeIds: List<Long>): Int {
                queued.add(memeIds.toList())
                check(!failQueue)
                return memeIds.size
            }

            override suspend fun resumePending() = Unit

            override suspend fun pauseQueue() = Unit

            override suspend fun resumeQueue() = Unit

            override suspend fun cancelQueue() = Unit

            override suspend fun retryFailed() = 0

            override suspend fun retryFailed(memeId: Long) = false

            override suspend fun failureReason(memeId: Long): String? = null

            override suspend fun simulateFailureForDebug(memeId: Long) = Unit

            override suspend fun reprocessAll() = 0

            override fun observeStatuses() = flowOf(emptyMap<Long, MediaIndexingStatus>())

            override fun observeRuns() = flowOf(emptyList<MediaIndexingRun>())

            override suspend fun clearFinishedRuns() = Unit

            override fun observeQueuePaused() = flowOf(false)
        }

    @Test
    fun oversizedBatchIsNeverPartiallyRestoredAndShrinkingRestoresDrafts() {
        val handle = SavedStateHandle()
        val vm = createViewModel(handle)
        val sources = List(10000) { "content://media/external/$it" }
        vm.setSources(sources)
        val draft = MemeDetails("cat", emptyList())
        vm.updateDetails(sources.first(), draft)
        assertEquals(sources, vm.state.value.sources)
        val restored = createViewModel(handle)
        assertTrue(restored.state.value.sources.isEmpty())
        assertEquals(ImportSummary.DraftUnavailable, restored.state.value.summary)
        vm.remove(sources.drop(1).toSet())
        assertEquals(
            mapOf(sources.first() to draft),
            createViewModel(handle).state.value.detailsBySource,
        )
    }

    @Test
    fun failedRetryIsVisible() =
        runTest(mainDispatcher.dispatcher) {
            val vm = createViewModel(SavedStateHandle())
            importFile = { ImportResult.Imported(meme) }
            failQueue = true
            vm.setSources(listOf("one"))
            vm.startImport()
            testScheduler.advanceUntilIdle()
            assertEquals(2, queued.size)
            assertEquals(ImportSummary.Interrupted(1, true), vm.state.value.summary)
        }

    @Test
    fun savedFileIsQueuedEvenWhenDetailsFail() =
        runTest(mainDispatcher.dispatcher) {
            val vm = createViewModel(SavedStateHandle())
            importFile = { ImportResult.Imported(meme) }
            failDetails = true
            vm.setSources(listOf("one"))
            vm.updateDetails("one", MemeDetails("cat", emptyList()))
            vm.startImport()
            testScheduler.advanceUntilIdle()
            assertEquals(listOf(listOf(7L)), queued)
            assertEquals(ImportSummary.Interrupted(1), vm.state.value.summary)
        }

    @Test
    fun retryRestoresDetailsOnlyForTheOriginalImport() =
        runTest(mainDispatcher.dispatcher) {
            val handle = SavedStateHandle()
            val vm = createViewModel(handle)
            val draft = MemeDetails("cat", listOf("pet"))
            vm.setSources(listOf("one"))
            vm.updateDetails("one", draft)
            importFile = { ImportResult.Imported(meme) }
            failDetails = true
            vm.startImport()
            testScheduler.advanceUntilIdle()
            failDetails = false
            val restored = createViewModel(handle)
            for (duplicate in
                listOf(
                    ImportResult.Duplicate(meme.copy(id = 8L)),
                    ImportResult.Duplicate(meme.copy(contentHash = "other")),
                    ImportResult.Duplicate(meme, inTrash = true),
                )) {
                importFile = { duplicate }
                restored.startImport()
                testScheduler.advanceUntilIdle()
                assertTrue(saved.isEmpty())
                assertEquals(draft, restored.state.value.detailsBySource["one"])
            }
            importFile = { ImportResult.Duplicate(meme) }
            val edit = MemeDetails("edited", emptyList())
            saved[meme.id] = edit
            restored.startImport()
            testScheduler.advanceUntilIdle()
            assertEquals(edit, saved[meme.id])
            assertEquals(
                ImportSummary.Completed(0, 0, 1, detailsConflict = true),
                restored.state.value.summary,
            )
            assertEquals(draft, restored.state.value.detailsBySource["one"])
            saved.clear()
            restored.startImport()
            testScheduler.advanceUntilIdle()
            assertEquals(draft, saved[meme.id])
            assertTrue(createViewModel(handle).state.value.sources.isEmpty())
            assertEquals(listOf(listOf(7L), listOf(7L)), queued)
        }

    @Test
    fun editingDraftAcrossSizeLimitRestoresTheWholeBatch() {
        val handle = SavedStateHandle()
        val vm = createViewModel(handle)
        vm.setSources(listOf("one", "two"))
        val draft = MemeDetails("cat", emptyList())
        vm.updateDetails("one", draft)
        vm.updateDetails("two", MemeDetails("x".repeat(65536), emptyList()))
        assertEquals(ImportSummary.DraftUnavailable, createViewModel(handle).state.value.summary)
        vm.updateDetails("two", draft)
        vm.updateDetails("one", draft.copy(description = "dog"))
        assertEquals(
            vm.state.value.detailsBySource,
            createViewModel(handle).state.value.detailsBySource,
        )
    }

    private fun createViewModel(savedState: SavedStateHandle) =
        ImportViewModel(
            importMemes = ImportMemesUseCase(repository, {}),
            detailsRepository = detailsRepository,
            saveMemeDetails = SaveMemeDetailsUseCase(detailsRepository),
            mediaIndexingRepository = mediaIndexingRepository,
            savedStateHandle = savedState,
            grants = { grantRequests.add(it) },
        )

    @Test
    fun onlyPickerGrantsAreRetainedUntilRemovalOrDismissal() =
        runTest(mainDispatcher.dispatcher) {
            importFile = { ImportResult.Imported(meme) }
            val vm = createViewModel(SavedStateHandle())
            vm.setSources(listOf("one", "two", "two"), explicitPick = true, persistAccess = true)
            testScheduler.advanceUntilIdle()
            assertEquals(setOf("one", "two"), grantRequests.last())
            vm.remove(setOf("one"))
            testScheduler.advanceUntilIdle()
            assertEquals(setOf("two"), grantRequests.last())
            vm.startImport(deleteOriginals = true)
            testScheduler.advanceUntilIdle()
            assertTrue(vm.state.value.sources.isEmpty())
            assertEquals(setOf("two"), grantRequests.last())
            vm.clearSummary()
            testScheduler.advanceUntilIdle()
            assertTrue(grantRequests.last().isEmpty())
        }

    @Test
    fun photoPickerRetainsFailedSourcesWithoutAllowingOriginalRemoval() =
        runTest(mainDispatcher.dispatcher) {
            importFile = {
                if (it == "ok") ImportResult.Imported(meme)
                else ImportResult.Failed(ImportFailure.SourceUnavailable)
            }
            val vm = createViewModel(SavedStateHandle())
            vm.setSources(listOf("ok", "bad"), persistAccess = true)
            vm.startImport(deleteOriginals = true)
            testScheduler.advanceUntilIdle()
            assertEquals(setOf("bad"), grantRequests.last())
            assertTrue((vm.state.value.summary as ImportSummary.Completed).originals.isEmpty())
            vm.setSources(listOf("shared"))
            testScheduler.advanceUntilIdle()
            assertTrue(grantRequests.last().isEmpty())
        }

    @Test
    fun `selection and removal preserve remaining sources`() {
        val savedState = SavedStateHandle()
        val viewModel = createViewModel(savedState)
        viewModel.setSources(listOf("one", "two", "one"))
        viewModel.toggle("one")
        viewModel.remove(viewModel.state.value.selected)

        assertEquals(listOf("two"), viewModel.state.value.sources)
        assertTrue(viewModel.state.value.selected.isEmpty())
        assertEquals(listOf("two"), createViewModel(savedState).state.value.sources)
    }

    @Test
    fun `failed files remain available for retry`() =
        runTest(mainDispatcher.dispatcher) {
            val viewModel = createViewModel(SavedStateHandle())
            viewModel.setSources(listOf("one", "two"))
            viewModel.startImport()
            testScheduler.advanceUntilIdle()

            assertEquals(listOf("one", "two"), viewModel.state.value.sources)
            assertEquals(ImportSummary.Completed(0, 0, 2), viewModel.state.value.summary)
        }

    @Test
    fun removalOnlyOfferedForSuccessfulExplicitPicks() =
        runTest(mainDispatcher.dispatcher) {
            importFile = {
                when (it) {
                    "ok" -> ImportResult.Imported(meme)
                    "trash" -> ImportResult.Duplicate(meme, inTrash = true)
                    "duplicate" -> ImportResult.Duplicate(meme)
                    else -> ImportResult.Failed(ImportFailure.SourceUnavailable)
                }
            }
            val vm = createViewModel(SavedStateHandle())
            vm.setSources(listOf("trash", "duplicate", "bad", "ok"), explicitPick = true)
            vm.startImport(deleteOriginals = true)
            testScheduler.advanceUntilIdle()
            val summary = vm.state.value.summary as ImportSummary.Completed
            assertEquals(1, summary.trashed)
            assertEquals("ok", summary.originals.single().source)
            assertEquals(meme.contentHash, summary.originals.single().hash)
        }

    @Test
    fun sharesAndRestoredDraftsCannotAuthorizeRemoval() =
        runTest(mainDispatcher.dispatcher) {
            importFile = { ImportResult.Imported(meme) }
            val state = SavedStateHandle()
            val picked = createViewModel(state)
            picked.setSources(listOf("picked"), explicitPick = true)
            val restored = createViewModel(state)
            val shared = createViewModel(SavedStateHandle())
            shared.setSources(listOf("shared"))
            for (vm in listOf(restored, shared, picked)) {
                vm.startImport(deleteOriginals = vm !== picked)
                testScheduler.advanceUntilIdle()
                assertTrue((vm.state.value.summary as ImportSummary.Completed).originals.isEmpty())
            }
        }

    @Test
    fun mixedBatchOnlyIndexesNewMediaAndRetainsFailedDrafts() =
        runTest(mainDispatcher.dispatcher) {
            importFile = {
                when (it) {
                    "new" -> ImportResult.Imported(meme)
                    "duplicate" -> ImportResult.Duplicate(meme.copy(id = 9))
                    else -> ImportResult.Failed(ImportFailure.UnsupportedMedia)
                }
            }
            val state = SavedStateHandle()
            val vm = createViewModel(state)
            vm.setSources(listOf("new", "duplicate", "bad"))
            val draft = MemeDetails("Кот", listOf(" тег "))
            vm.state.value.sources.forEach { vm.updateDetails(it, draft) }
            vm.startImport()
            testScheduler.advanceUntilIdle()

            assertEquals(ImportSummary.Completed(1, 1, 1), vm.state.value.summary)
            assertEquals(mapOf(7L to draft.copy(tags = listOf("тег"))), saved)
            assertEquals(listOf(listOf(7L)), queued)
            assertEquals(mapOf("bad" to draft), vm.state.value.detailsBySource)
            assertEquals(listOf("bad"), createViewModel(state).state.value.sources)
        }

    @Test
    fun interruptionQueuesCompletedFilesAndRetrySkipsThem() =
        runTest(mainDispatcher.dispatcher) {
            val state = SavedStateHandle()
            val vm = createViewModel(state)
            vm.setSources(listOf("a", "b", "c"))
            importFile = { if (it == "a") ImportResult.Imported(meme) else error("Read failed") }
            vm.startImport()
            testScheduler.advanceUntilIdle()
            assertEquals(ImportSummary.Interrupted(1), vm.state.value.summary)
            assertEquals(listOf("b", "c"), createViewModel(state).state.value.sources)
            assertEquals(listOf(listOf(7L)), queued)

            importFile = { ImportResult.Imported(meme.copy(id = if (it == "b") 8L else 9L)) }
            vm.startImport()
            testScheduler.advanceUntilIdle()
            assertEquals(listOf("a", "b", "b", "c"), attempts)
            assertEquals(listOf(listOf(7L), listOf(8L, 9L)), queued)
            assertEquals(ImportSummary.Completed(2, 0, 0), vm.state.value.summary)
            assertTrue(createViewModel(state).state.value.sources.isEmpty())
        }

    @Test
    fun repeatedStartCannotLaunchTwoImportsAndEmptySelectionDoesNothing() =
        runTest(mainDispatcher.dispatcher) {
            val vm = createViewModel(SavedStateHandle())
            vm.startImport()
            assertEquals(ImportUiState(), vm.state.value)
            vm.setSources(listOf("a", "a", "b"))
            repeat(2) { vm.startImport() }
            testScheduler.advanceUntilIdle()
            assertEquals(listOf("a", "b"), attempts)
            assertTrue(queued.isEmpty())
        }

    @Test
    fun removingSelectionDiscardsOnlyItsDrafts() {
        val vm = createViewModel(SavedStateHandle())
        val details = MemeDetails("Кот", emptyList())
        vm.setSources(listOf("a", "b"))
        vm.updateDetails("a", details)
        vm.updateDetails("b", details)
        vm.selectAll()
        vm.toggle("b")
        vm.remove(vm.state.value.selected)
        assertEquals(mapOf("b" to details), vm.state.value.detailsBySource)
        assertTrue(vm.state.value.selected.isEmpty())
    }

    @Test
    fun incomingShareWaitsForNextBatch() =
        runTest(mainDispatcher.dispatcher) {
            val handle = SavedStateHandle()
            val vm = createViewModel(handle)
            importFile = { ImportResult.Imported(meme) }
            vm.setSources(listOf("first"))
            vm.startImport()
            vm.setSources(listOf("first", "second"))
            assertTrue(vm.state.value.importing)
            testScheduler.advanceUntilIdle()
            assertEquals(listOf("first"), attempts)
            assertEquals(listOf("second"), createViewModel(handle).state.value.sources)
        }

    @Test
    fun recreationKeepsOnlyRemainingDrafts() {
        val handle = SavedStateHandle()
        val vm = createViewModel(handle)
        val details = MemeDetails("Кот", listOf("Окно", "Cat"))
        vm.setSources(listOf("first", "second"))
        vm.updateDetails("first", details)
        vm.updateDetails("second", details)
        vm.remove(setOf("first"))
        assertEquals(
            mapOf("second" to details),
            createViewModel(handle).state.value.detailsBySource,
        )
    }
}

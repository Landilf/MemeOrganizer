package ru.landilf.memeorganizer.presentation.search

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.core.logging.SearchActionLogWriter
import ru.landilf.memeorganizer.domain.model.ml.IndexingProfile
import ru.landilf.memeorganizer.domain.model.search.MemeSearchResult
import ru.landilf.memeorganizer.domain.model.search.SearchPreparation
import ru.landilf.memeorganizer.domain.repository.MemeSearchRepository
import ru.landilf.memeorganizer.domain.usecase.search.PrepareMemeSearchUseCase
import ru.landilf.memeorganizer.domain.usecase.search.SearchMemesUseCase
import ru.landilf.memeorganizer.fixtures.MainDispatcherRule
import ru.landilf.memeorganizer.fixtures.imageMeme

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {
    @get:Rule val mainDispatcher = MainDispatcherRule()
    private val queries = mutableListOf<String>()
    private val actions = mutableListOf<JSONObject>()
    private val failures = mutableListOf<Throwable>()
    private val meme = imageMeme(fileName = "cat.png")

    private fun result(id: String) = MemeSearchResult(meme, id, 2, 1, 0.8f, 0.9f, 0.7f)

    private var prepareModel: suspend () -> SearchPreparation = { SearchPreparation(true, 1) }
    private var respond: suspend (String) -> List<MemeSearchResult> = { listOf(result(it)) }
    private val needsProcessing = MutableStateFlow(false)
    private val repository =
        object : MemeSearchRepository {
            override fun observeNeedsProcessing() = needsProcessing

            override suspend fun prepare() = prepareModel()

            override suspend fun search(query: String): List<MemeSearchResult> {
                queries.add(query)
                return respond(query)
            }

            override suspend fun keepEncoderReady() = error("Unexpected warmup")

            override suspend fun reindexAll() = error("Unexpected reindex")

            override suspend fun indexMeme(memeId: Long, profile: IndexingProfile?) =
                error("Unexpected indexing")
        }

    private fun create() =
        SearchViewModel(
            PrepareMemeSearchUseCase(repository),
            SearchMemesUseCase(repository),
            SearchActionLogWriter { type, payload ->
                assertEquals("search_action", type)
                actions.add(payload)
            },
        ) { error, _ ->
            failures.add(error)
        }

    @Test
    fun onlyLatestInputDuringPreparationIsSearched() =
        runTest(mainDispatcher.dispatcher) {
            val vm = create()
            vm.updateQuery("ко")
            vm.updateQuery("кот")
            advanceUntilIdle()
            assertEquals(listOf("кот"), queries)
            assertEquals(listOf(result("кот")), vm.state.value.results)
            assertFalse(vm.state.value.preparing)
        }

    @Test
    fun missingModelPreservesInputWithoutSearching() =
        runTest(mainDispatcher.dispatcher) {
            prepareModel = { SearchPreparation(false, 0) }
            val vm = create()
            vm.updateQuery("кот")
            advanceUntilIdle()
            assertEquals(SearchUiState(query = "кот", preparing = false), vm.state.value)
            assertEquals(R.string.search_model_not_installed, vm.state.value.preparationMessage)
            assertTrue(queries.isEmpty())
        }

    @Test
    fun preparationFailureIsVisible() =
        runTest(mainDispatcher.dispatcher) {
            prepareModel = { error("Unavailable") }
            val vm = create()
            advanceUntilIdle()
            assertTrue(vm.state.value.error)
            assertEquals(R.string.search_error, vm.state.value.preparationMessage)
            assertFalse(vm.state.value.preparing)
            assertEquals(1, failures.size)
        }

    @Test
    fun typingRestartsDebounce() =
        runTest(mainDispatcher.dispatcher) {
            val vm = create()
            runCurrent()
            vm.updateQuery("ко")
            advanceTimeBy(150)
            vm.updateQuery("кот")
            advanceTimeBy(199)
            runCurrent()
            assertTrue(queries.isEmpty())
            advanceTimeBy(1)
            runCurrent()
            assertEquals(listOf("кот"), queries)
        }

    @Test
    fun whitespaceCancelsPendingQuery() =
        runTest(mainDispatcher.dispatcher) {
            val vm = create()
            runCurrent()
            vm.updateQuery("кот")
            vm.updateQuery("  ")
            advanceUntilIdle()
            assertTrue(queries.isEmpty())
            assertFalse(vm.state.value.preparing)
        }

    @Test
    fun replacingRunningQueryCancelsWorkWithoutReportingError() =
        runTest(mainDispatcher.dispatcher) {
            var cancelled = false
            respond = {
                if (it == "old")
                    try {
                        awaitCancellation()
                    } finally {
                        cancelled = true
                    }
                listOf(result(it))
            }
            val vm = create()
            vm.updateQuery("old")
            advanceUntilIdle()
            vm.updateQuery("new")
            advanceUntilIdle()
            assertTrue(cancelled)
            assertTrue(failures.isEmpty())
            assertEquals(listOf(result("new")), vm.state.value.results)
        }

    @Test
    fun lateResponseCannotReplaceNewerResults() =
        runTest(mainDispatcher.dispatcher) {
            val gate = CompletableDeferred<Unit>()
            respond = {
                if (it == "old") withContext(NonCancellable) { gate.await() }
                listOf(result(it))
            }
            val vm = create()
            vm.updateQuery("old")
            advanceUntilIdle()
            vm.updateQuery("new")
            advanceUntilIdle()
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(listOf(result("new")), vm.state.value.results)
        }

    @Test
    fun sameQueryCanBeRetriedAfterFailure() =
        runTest(mainDispatcher.dispatcher) {
            respond = { error("Failed") }
            val vm = create()
            vm.updateQuery("кот")
            advanceUntilIdle()
            assertTrue(vm.state.value.error)
            assertFalse(vm.state.value.preparing)
            respond = { listOf(result(it)) }
            vm.updateQuery("кот")
            advanceUntilIdle()
            assertFalse(vm.state.value.error)
            assertEquals(1, vm.state.value.results.size)
            assertEquals(1, failures.size)
        }

    @Test
    fun processingHintTracksUnfinishedFilesOnlyForEmptyResults() =
        runTest(mainDispatcher.dispatcher) {
            respond = { if (it == "нет") emptyList() else listOf(result(it)) }
            needsProcessing.value = true
            val vm = create()
            vm.updateQuery("нет")
            runCurrent()
            assertFalse(vm.state.value.showProcessingHint)
            advanceUntilIdle()
            assertTrue(vm.state.value.showProcessingHint)

            needsProcessing.value = false
            runCurrent()
            assertFalse(vm.state.value.showProcessingHint)
            needsProcessing.value = true
            runCurrent()
            assertTrue(vm.state.value.showProcessingHint)

            vm.updateQuery("кот")
            assertFalse(vm.state.value.showProcessingHint)
            advanceUntilIdle()
            assertFalse(vm.state.value.showProcessingHint)
            assertEquals(0, needsProcessing.subscriptionCount.value)
        }

    @Test
    fun errorsAndBlankQueriesNeverSuggestProcessing() =
        runTest(mainDispatcher.dispatcher) {
            respond = { error("Failed") }
            needsProcessing.value = true
            val vm = create()
            vm.updateQuery("кот")
            advanceUntilIdle()
            assertTrue(vm.state.value.error)
            assertFalse(vm.state.value.showProcessingHint)
            vm.updateQuery(" ")
            advanceUntilIdle()
            assertFalse(vm.state.value.showProcessingHint)
            assertEquals(0, needsProcessing.subscriptionCount.value)
        }

    @Test
    fun emptyResultsAreNotAnErrorOrAnAbandonedImpression() =
        runTest(mainDispatcher.dispatcher) {
            respond = { emptyList() }
            val vm = create()
            vm.updateQuery("xyz")
            advanceUntilIdle()
            vm.abandonCurrentSearch()
            advanceUntilIdle()
            assertFalse(vm.state.value.error)
            assertFalse(vm.state.value.preparing)
            assertTrue(actions.isEmpty())
        }

    @Test
    fun abandoningTwiceRecordsOneEventWithoutFileData() =
        runTest(mainDispatcher.dispatcher) {
            val vm = create()
            vm.updateQuery("cat")
            advanceUntilIdle()
            repeat(2) { vm.abandonCurrentSearch() }
            advanceUntilIdle()
            val event = actions.single()
            assertEquals("abandon", event.getString("action_type"))
            assertFalse(event.has("file_hash"))
            assertFalse(event.has("rank"))
        }

    @Test
    fun openingResultSuppressesAbandonAndReformulate() =
        runTest(mainDispatcher.dispatcher) {
            val vm = create()
            vm.updateQuery("cat")
            advanceUntilIdle()
            vm.open(vm.state.value.results.single())
            vm.abandonCurrentSearch()
            vm.updateQuery("dog")
            advanceUntilIdle()
            val event = actions.single()
            assertEquals("open", event.getString("action_type"))
            assertEquals("hash", event.getString("file_hash"))
            assertEquals(2, event.getInt("rank"))
        }

    @Test
    fun editingClearsOldResultsAndRecordsOneReformulation() =
        runTest(mainDispatcher.dispatcher) {
            val vm = create()
            vm.updateQuery("cat")
            advanceUntilIdle()
            vm.updateQuery("do")
            assertTrue(vm.state.value.results.isEmpty())
            vm.updateQuery("dog")
            advanceUntilIdle()
            assertEquals("reformulate", actions.single().getString("action_type"))
            assertEquals("cat", actions.single().getString("search_id"))
        }
}

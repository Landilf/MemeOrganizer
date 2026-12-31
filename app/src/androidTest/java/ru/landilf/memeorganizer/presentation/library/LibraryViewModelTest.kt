package ru.landilf.memeorganizer.presentation.library

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import ru.landilf.memeorganizer.data.indexing.ActiveIndexingStages
import ru.landilf.memeorganizer.data.indexing.IndexingEstimateSource
import ru.landilf.memeorganizer.data.logging.SearchActionLogWriter
import ru.landilf.memeorganizer.data.ml.LocalModelInstaller
import ru.landilf.memeorganizer.data.search.QueryEmbeddingCache
import ru.landilf.memeorganizer.data.settings.ShareUsageStore
import ru.landilf.memeorganizer.data.storage.database.AppDatabase
import ru.landilf.memeorganizer.data.update.UpdateHistoryStore
import ru.landilf.memeorganizer.domain.model.album.Album
import ru.landilf.memeorganizer.domain.model.importing.ImportResult
import ru.landilf.memeorganizer.domain.model.importing.ImportSource
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.model.meme.MemeDetails
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingRun
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingStatus
import ru.landilf.memeorganizer.domain.repository.*
import ru.landilf.memeorganizer.domain.usecase.album.*
import ru.landilf.memeorganizer.domain.usecase.meme.*
import ru.landilf.memeorganizer.fixtures.testDatabase

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class LibraryViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var db: AppDatabase
    private lateinit var cache: QueryEmbeddingCache
    private lateinit var history: UpdateHistoryStore
    private lateinit var root: File
    private val saved = mutableMapOf<Long, MemeDetails>()
    private val indexed = mutableListOf<Long>()
    private var loadDetails: suspend (Long) -> MemeDetails = {
        MemeDetails("initial", listOf("tag"))
    }
    private var deleteDetails: suspend (Set<Long>) -> Unit = {}
    private var enqueueBatch: suspend (List<Long>) -> Int = { it.size }
    private var pause: suspend () -> Unit = {}
    private var resume: suspend () -> Unit = {}
    private var cancel: suspend () -> Unit = {}
    private var failure: suspend (Long) -> String? = { null }
    private var retry: suspend (Long) -> Boolean = { false }

    private val details =
        object : MemeDetailsRepository {
            override fun observeTags() =
                flowOf(emptyList<ru.landilf.memeorganizer.domain.model.meme.TagSuggestion>())

            override suspend fun load(memeId: Long) = loadDetails(memeId)

            override suspend fun save(memeId: Long, details: MemeDetails) {
                saved[memeId] = details
            }

            override suspend fun setFavorite(memeId: Long, isFavorite: Boolean) = Unit

            override suspend fun markUsed(memeId: Long) = Unit

            override suspend fun delete(memeIds: Set<Long>, toTrash: Boolean) =
                deleteDetails(memeIds)
        }
    private val indexing =
        object : MediaIndexingRepository {
            override suspend fun enqueue(memeId: Long) {
                indexed.add(memeId)
            }

            override suspend fun enqueueAll(memeIds: List<Long>) = enqueueBatch(memeIds)

            override suspend fun resumePending() = Unit

            override suspend fun pauseQueue() = pause()

            override suspend fun resumeQueue() = resume()

            override suspend fun cancelQueue() = cancel()

            override suspend fun retryFailed() = 0

            override suspend fun retryFailed(memeId: Long) = retry(memeId)

            override suspend fun failureReason(memeId: Long): String? = failure(memeId)

            override suspend fun simulateFailureForDebug(memeId: Long) = Unit

            override suspend fun reprocessAll() = 0

            override fun observeStatuses() = flowOf(emptyMap<Long, MediaIndexingStatus>())

            override fun observeRuns() = flowOf(emptyList<MediaIndexingRun>())

            override suspend fun clearFinishedRuns() = Unit

            override fun observeQueuePaused() = flowOf(false)
        }
    private val albums =
        object : AlbumRepository {
            override fun observeAlbums() = flowOf(emptyList<Album>())

            override fun observeMemes(albumId: Long) = flowOf(emptyList<Meme>())

            override suspend fun create(name: String, memeIds: Set<Long>, hideFromHome: Boolean) =
                true

            override suspend fun edit(albumId: Long, name: String, hideFromHome: Boolean) = true

            override fun observeMemeIds(albumIds: Set<Long>) = flowOf(emptyMap<Long, List<Long>>())

            override suspend fun delete(albumIds: Set<Long>) = Unit

            override suspend fun addMemes(albumId: Long, memeIds: Set<Long>) = Unit

            override suspend fun removeMemes(albumId: Long, memeIds: Set<Long>) = Unit
        }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        val app = ApplicationProvider.getApplicationContext<Context>()
        root = File(app.cacheDir, "library-vm-${UUID.randomUUID()}").apply { mkdirs() }
        val context =
            object : ContextWrapper(app) {
                override fun getFilesDir() = root

                override fun getDatabasePath(name: String) = File(root, name)
            }
        db = testDatabase(app)
        cache = QueryEmbeddingCache(context)
        history = UpdateHistoryStore(context)
        testContext = context
    }

    private lateinit var testContext: Context

    @After
    fun tearDown() {
        history.close()
        cache.close()
        db.close()
        root.deleteRecursively()
        Dispatchers.resetMain()
    }

    private fun create(): LibraryViewModel {
        val memes =
            object : MemeRepository {
                override fun observeMemes() = flowOf(emptyList<Meme>())

                override suspend fun importMeme(source: ImportSource): ImportResult =
                    error("Unexpected import")
            }
        val thumbnails =
            object : MemeThumbnailRepository {
                override suspend fun scheduleMissing() = Unit

                override suspend fun scheduleAfterRestore() = Unit

                override suspend fun delete(storedFileName: String) = Unit
            }
        val export =
            object : MemeExportRepository {
                override suspend fun export(meme: Meme, destination: Uri) = Unit
            }
        return LibraryViewModel(
            ObserveMemesUseCase(memes),
            ObserveAlbumsUseCase(albums),
            ObserveAlbumMemesUseCase(albums),
            details,
            SaveMemeDetailsUseCase(details),
            SetMemeFavoriteUseCase(details),
            MarkMemeUsedUseCase(details),
            CreateAlbumUseCase(albums),
            AddMemesToAlbumUseCase(albums),
            EditAlbumUseCase(albums),
            DeleteAlbumUseCase(albums),
            RemoveMemesFromAlbumUseCase(albums),
            export,
            indexing,
            thumbnails,
            SearchActionLogWriter { _, _ -> },
            LocalModelInstaller(testContext, cache),
            ActiveIndexingStages(),
            IndexingEstimateSource(testContext, db.mediaIndexingDao()),
            history,
            ShareUsageStore(testContext),
        )
    }

    @Test
    fun saveValidEditTrimsTagsAndSchedulesIndexingOnce() =
        runTest(dispatcher) {
            val vm = create()
            vm.openEditor(7)
            runCurrent()
            vm.updateDescription("new")
            vm.updateTags(listOf(" cat "))
            vm.saveEditor()
            vm.saveEditor()
            advanceUntilIdle()
            assertEquals(MemeDetails("new", listOf("cat")), saved[7])
            assertEquals(listOf(7L), indexed)
            assertNull(vm.edit.value)
        }

    @Test
    fun invalidEditKeepsEditorAndDoesNotIndex() =
        runTest(dispatcher) {
            val vm = create()
            vm.openEditor(7)
            runCurrent()
            vm.updateTags(listOf("cat", " CAT "))
            vm.saveEditor()
            advanceUntilIdle()
            assertTrue(requireNotNull(vm.edit.value).error)
            assertTrue(saved.isEmpty())
            assertTrue(indexed.isEmpty())
            vm.updateTags(listOf("cat"))
            assertFalse(requireNotNull(vm.edit.value).error)
        }

    @Test
    fun lateEditorLoadCannotOverwriteAnotherMeme() =
        runTest(dispatcher) {
            val gate = CompletableDeferred<MemeDetails>()
            loadDetails = { if (it == 1L) gate.await() else MemeDetails("second", emptyList()) }
            val vm = create()
            vm.openEditor(1)
            runCurrent()
            vm.openEditor(2)
            runCurrent()
            gate.complete(MemeDetails("first", emptyList()))
            advanceUntilIdle()
            assertEquals(2L, requireNotNull(vm.edit.value).memeId)
            assertEquals("second", requireNotNull(vm.edit.value).description)
        }

    @Test
    fun deleteFailureIsShownAndCanBeDismissed() =
        runTest(dispatcher) {
            deleteDetails = { error("disk error") }
            val vm = create()
            vm.delete(setOf(7))
            advanceUntilIdle()
            assertTrue(vm.deleteError.value)
            vm.clearDeleteError()
            assertFalse(vm.deleteError.value)
        }

    @Test
    fun manualIndexingIgnoresDuplicateRequestWhileBusy() =
        runTest(dispatcher) {
            val gate = CompletableDeferred<Int>()
            var calls = 0
            enqueueBatch = {
                calls++
                gate.await()
            }
            val vm = create()
            val completed = mutableListOf<Int>()
            vm.scheduleManualIndexing(listOf(1), { completed.add(it) }) {
                error("Unexpected failure")
            }
            vm.scheduleManualIndexing(listOf(2), { completed.add(it) }) {
                error("Unexpected failure")
            }
            runCurrent()
            assertTrue(vm.manualIndexingInProgress.value)
            gate.complete(1)
            advanceUntilIdle()
            assertEquals(1, calls)
            assertEquals(listOf(1), completed)
            assertFalse(vm.manualIndexingInProgress.value)
        }

    @Test
    fun queueActionsExecuteInUserOrderEvenWhenPauseIsSuspended() =
        runTest(dispatcher) {
            val gate = CompletableDeferred<Unit>()
            val events = mutableListOf<String>()
            pause = {
                events.add("pause-start")
                gate.await()
                events.add("pause-end")
            }
            resume = { events.add("resume") }
            cancel = { events.add("cancel") }
            val vm = create()
            vm.pauseIndexingQueue()
            vm.resumeIndexingQueue()
            vm.cancelIndexingQueue()
            runCurrent()
            assertEquals(listOf("pause-start"), events)
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(listOf("pause-start", "pause-end", "resume", "cancel"), events)
        }

    @Test
    fun failedRetryKeepsReasonUntilSchedulingSucceeds() =
        runTest(dispatcher) {
            failure = { "recognition failed" }
            var retrySucceeds = false
            val ids = mutableListOf<Long>()
            retry = { id ->
                ids.add(id)
                retrySucceeds
            }
            val vm = create()
            vm.openIndexingFailure(7)
            advanceUntilIdle()
            assertEquals(IndexingFailureState(7, "recognition failed"), vm.indexingFailure.value)
            vm.retryIndexingFailure()
            advanceUntilIdle()
            assertEquals(IndexingFailureState(7, "recognition failed"), vm.indexingFailure.value)
            retrySucceeds = true
            vm.retryIndexingFailure()
            advanceUntilIdle()
            assertNull(vm.indexingFailure.value)
            assertEquals(listOf(7L, 7L), ids)
        }

    @Test
    fun missingFailureReasonDoesNotOpenErrorDetails() =
        runTest(dispatcher) {
            val vm = create()
            vm.openIndexingFailure(7)
            advanceUntilIdle()
            assertNull(vm.indexingFailure.value)
        }

    @Test
    fun failedSchedulingReleasesBusyStateAndAllowsRetry() =
        runTest(dispatcher) {
            val vm = create()
            var failures = 0
            val completed = mutableListOf<Int>()
            enqueueBatch = { error("scheduler unavailable") }
            vm.scheduleManualIndexing(listOf(7), { completed.add(it) }) { failures++ }
            advanceUntilIdle()
            assertEquals(1, failures)
            assertFalse(vm.manualIndexingInProgress.value)
            assertTrue(completed.isEmpty())
            enqueueBatch = { it.size }
            vm.scheduleManualIndexing(listOf(7), { completed.add(it) }) { failures++ }
            advanceUntilIdle()
            assertEquals(listOf(1), completed)
            assertEquals(1, failures)
        }
}

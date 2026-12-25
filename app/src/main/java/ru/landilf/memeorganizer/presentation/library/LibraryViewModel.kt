package ru.landilf.memeorganizer.presentation.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.core.logging.SearchActionLogWriter
import ru.landilf.memeorganizer.data.indexing.ActiveIndexingStages
import ru.landilf.memeorganizer.data.indexing.IndexingEstimateData
import ru.landilf.memeorganizer.data.indexing.IndexingEstimateSource
import ru.landilf.memeorganizer.data.ml.LocalModelInstaller
import ru.landilf.memeorganizer.data.update.UpdateHistoryStore
import ru.landilf.memeorganizer.domain.model.album.Album
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.model.meme.MemeDetails
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingProgress
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingRun
import ru.landilf.memeorganizer.domain.repository.MediaIndexingRepository
import ru.landilf.memeorganizer.domain.repository.MemeDetailsRepository
import ru.landilf.memeorganizer.domain.repository.MemeExportRepository
import ru.landilf.memeorganizer.domain.repository.MemeThumbnailRepository
import ru.landilf.memeorganizer.domain.usecase.album.AddMemesToAlbumUseCase
import ru.landilf.memeorganizer.domain.usecase.album.CreateAlbumUseCase
import ru.landilf.memeorganizer.domain.usecase.album.DeleteAlbumUseCase
import ru.landilf.memeorganizer.domain.usecase.album.ObserveAlbumMemesUseCase
import ru.landilf.memeorganizer.domain.usecase.album.ObserveAlbumsUseCase
import ru.landilf.memeorganizer.domain.usecase.album.RemoveMemesFromAlbumUseCase
import ru.landilf.memeorganizer.domain.usecase.album.RenameAlbumUseCase
import ru.landilf.memeorganizer.domain.usecase.meme.MarkMemeUsedUseCase
import ru.landilf.memeorganizer.domain.usecase.meme.ObserveMemesUseCase
import ru.landilf.memeorganizer.domain.usecase.meme.SaveMemeDetailsUseCase
import ru.landilf.memeorganizer.domain.usecase.meme.SetMemeFavoriteUseCase

enum class AlbumNameError {
    EmptyName,
    Duplicate,
    Failed,
}

data class EditState(
    val memeId: Long,
    val description: String = "",
    val tags: List<String> = emptyList(),
    val original: MemeDetails? = null,
    val loading: Boolean = true,
    val saving: Boolean = false,
    val error: Boolean = false,
)

data class IndexingFailureState(val memeId: Long, val reason: String)

data class AlbumMemesState(val albumId: Long? = null, val memes: List<Meme>? = null)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LibraryViewModel
@Inject
constructor(
    observeMemes: ObserveMemesUseCase,
    observeAlbums: ObserveAlbumsUseCase,
    observeAlbumMemes: ObserveAlbumMemesUseCase,
    private val detailsRepository: MemeDetailsRepository,
    private val saveDetails: SaveMemeDetailsUseCase,
    private val setMemeFavorite: SetMemeFavoriteUseCase,
    private val recordMemeUsage: MarkMemeUsedUseCase,
    private val createNewAlbum: CreateAlbumUseCase,
    private val addMemes: AddMemesToAlbumUseCase,
    private val renameAlbumUseCase: RenameAlbumUseCase,
    private val deleteAlbumUseCase: DeleteAlbumUseCase,
    private val removeMemesFromAlbumUseCase: RemoveMemesFromAlbumUseCase,
    private val memeExportRepository: MemeExportRepository,
    private val mediaIndexingRepository: MediaIndexingRepository,
    private val memeThumbnailRepository: MemeThumbnailRepository,
    private val searchActionLog: SearchActionLogWriter,
    private val modelInstaller: LocalModelInstaller,
    private val activeIndexingStages: ActiveIndexingStages,
    indexingEstimateSource: IndexingEstimateSource,
    private val updateHistory: UpdateHistoryStore,
) : ViewModel() {
    init {
        viewModelScope.launch { memeThumbnailRepository.scheduleMissing() }
        viewModelScope.launch { modelInstaller.activePackage() }
    }

    val modelAvailable = modelInstaller.modelAvailable
    val indexingStages = activeIndexingStages.stages
    val indexingEstimateData =
        indexingEstimateSource.estimates
            .map<IndexingEstimateData, IndexingEstimateData?> { it }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val memes: StateFlow<List<Meme>?> =
        observeMemes().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val albums: StateFlow<List<Album>?> =
        observeAlbums().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private val openedAlbumId = MutableStateFlow<Long?>(null)
    val albumMemes =
        openedAlbumId
            .flatMapLatest { albumId ->
                if (albumId == null) {
                    flowOf(AlbumMemesState())
                } else {
                    observeAlbumMemes(albumId)
                        .map { memes -> AlbumMemesState(albumId, memes) }
                        .onStart { emit(AlbumMemesState(albumId)) }
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AlbumMemesState())
    val tags =
        detailsRepository
            .observeTags()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val indexingStatuses =
        mediaIndexingRepository
            .observeStatuses()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    val indexingRuns: StateFlow<List<MediaIndexingRun>?> =
        mediaIndexingRepository
            .observeRuns()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val updateRuns =
        updateHistory
            .observe()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val indexingProgress =
        indexingRuns
            .map { runs -> MediaIndexingProgress.from(runs.orEmpty().filter { it.isActive }) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val indexingQueuePaused =
        mediaIndexingRepository
            .observeQueuePaused()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    private val _indexingHistoryClearError = MutableStateFlow(false)
    val indexingHistoryClearError = _indexingHistoryClearError.asStateFlow()
    private val _manualIndexingInProgress = MutableStateFlow(false)
    val manualIndexingInProgress = _manualIndexingInProgress.asStateFlow()
    private val _edit = MutableStateFlow<EditState?>(null)
    val edit = _edit.asStateFlow()
    private val _indexingFailure = MutableStateFlow<IndexingFailureState?>(null)
    val indexingFailure = _indexingFailure.asStateFlow()
    private val _deleteError = MutableStateFlow(false)
    val deleteError = _deleteError.asStateFlow()
    private val _albumCreationError = MutableStateFlow<AlbumNameError?>(null)
    val albumCreationError = _albumCreationError.asStateFlow()
    private val _albumRenameError = MutableStateFlow<AlbumNameError?>(null)
    val albumRenameError = _albumRenameError.asStateFlow()

    fun clearIndexingHistory() {
        _indexingHistoryClearError.value = false
        viewModelScope.launch {
            try {
                mediaIndexingRepository.clearFinishedRuns()
                updateHistory.clear()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AppLogger.mlError(error) { "media_indexing.history_clear.failed" }
                _indexingHistoryClearError.value = true
            }
        }
    }

    fun dismissIndexingHistoryClearError() {
        _indexingHistoryClearError.value = false
    }

    fun openEditor(id: Long) {
        _edit.value = EditState(id)
        viewModelScope.launch {
            try {
                val details = detailsRepository.load(id)
                _edit.update {
                    if (it?.memeId == id)
                        it.copy(
                            description = details.description,
                            tags = details.tags,
                            original = details,
                            loading = false,
                        )
                    else it
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _edit.update {
                    if (it?.memeId == id) it.copy(loading = false, error = true) else it
                }
            }
        }
    }

    fun updateDescription(value: String) {
        _edit.update { it?.copy(description = value, error = false) }
    }

    fun updateTags(value: List<String>) {
        _edit.update { it?.copy(tags = value, error = false) }
    }

    fun closeEditor() {
        _edit.value = null
    }

    fun saveEditor() {
        val current = _edit.value ?: return
        if (current.loading || current.saving || current.original == null) return
        _edit.update { it?.copy(saving = true, error = false) }
        viewModelScope.launch {
            try {
                saveDetails(current.memeId, MemeDetails(current.description, current.tags))
                _edit.update { if (it?.memeId == current.memeId) null else it }
                launch { mediaIndexingRepository.enqueue(current.memeId) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _edit.update {
                    if (it?.memeId == current.memeId) it.copy(saving = false, error = true) else it
                }
            }
        }
    }

    fun scheduleManualIndexing(
        memeIds: List<Long>,
        onScheduled: (Int) -> Unit,
        onError: () -> Unit,
    ) {
        if (_manualIndexingInProgress.value) return
        _manualIndexingInProgress.value = true
        viewModelScope.launch {
            try {
                val count = mediaIndexingRepository.enqueueAll(memeIds)
                onScheduled(count)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AppLogger.app {
                    "media_indexing.manual_schedule.failed type=${error.javaClass.simpleName}"
                }
                onError()
            } finally {
                _manualIndexingInProgress.value = false
            }
        }
    }

    private var queueOperation: Job? = null

    private fun enqueueQueueOperation(action: suspend () -> Unit) {
        val previous = queueOperation
        queueOperation =
            viewModelScope.launch {
                previous?.join()
                action()
            }
    }

    fun pauseIndexingQueue() {
        enqueueQueueOperation { mediaIndexingRepository.pauseQueue() }
    }

    fun resumeIndexingQueue() {
        enqueueQueueOperation { mediaIndexingRepository.resumeQueue() }
    }

    fun cancelIndexingQueue() {
        enqueueQueueOperation { mediaIndexingRepository.cancelQueue() }
    }

    fun openIndexingFailure(memeId: Long) {
        viewModelScope.launch {
            val reason = mediaIndexingRepository.failureReason(memeId) ?: return@launch
            _indexingFailure.value = IndexingFailureState(memeId, reason)
        }
    }

    fun dismissIndexingFailure() {
        _indexingFailure.value = null
    }

    fun retryIndexingFailure() {
        val failure = _indexingFailure.value ?: return
        viewModelScope.launch {
            if (mediaIndexingRepository.retryFailed(failure.memeId)) {
                _indexingFailure.value = null
            }
        }
    }

    fun delete(ids: Set<Long>) {
        viewModelScope.launch {
            try {
                detailsRepository.delete(ids)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _deleteError.value = true
            }
        }
    }

    fun clearDeleteError() {
        _deleteError.value = false
    }

    fun setFavorite(meme: Meme, isFavorite: Boolean, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                setMemeFavorite(meme.id, isFavorite)
                onSuccess()
            } catch (e: CancellationException) {
                throw e
            } catch (error: Exception) {
                AppLogger.app { "favorite.update.failed type=${error.javaClass.simpleName}" }
            }
        }
    }

    fun markMemeUsed(memeId: Long) {
        viewModelScope.launch {
            try {
                recordMemeUsage(memeId)
            } catch (e: CancellationException) {
                throw e
            } catch (error: Exception) {
                AppLogger.app { "meme.usage.update.failed type=${error.javaClass.simpleName}" }
            }
        }
    }

    fun exportMeme(meme: Meme, destination: Uri, onSuccess: () -> Unit, onFailure: () -> Unit) {
        viewModelScope.launch {
            try {
                memeExportRepository.export(meme, destination)
                recordMemeUsage(meme.id)
                onSuccess()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AppLogger.app { "media.export.failed type=${error.javaClass.simpleName}" }
                onFailure()
            }
        }
    }

    fun createAlbum(name: String, onCreated: () -> Unit) {
        _albumCreationError.value = null
        viewModelScope.launch {
            try {
                if (createNewAlbum(name)) onCreated()
                else _albumCreationError.value = AlbumNameError.Duplicate
            } catch (e: IllegalArgumentException) {
                _albumCreationError.value = AlbumNameError.EmptyName
            } catch (e: CancellationException) {
                throw e
            } catch (error: Exception) {
                AppLogger.app { "album.create.failed type=${error.javaClass.simpleName}" }
                _albumCreationError.value = AlbumNameError.Failed
            }
        }
    }

    fun clearAlbumCreationError() {
        _albumCreationError.value = null
    }

    fun renameAlbum(albumId: Long, name: String, onRenamed: () -> Unit) {
        _albumRenameError.value = null
        viewModelScope.launch {
            try {
                if (renameAlbumUseCase(albumId, name)) {
                    onRenamed()
                } else {
                    _albumRenameError.value = AlbumNameError.Duplicate
                }
            } catch (e: IllegalArgumentException) {
                _albumRenameError.value = AlbumNameError.EmptyName
            } catch (e: CancellationException) {
                throw e
            } catch (error: Exception) {
                AppLogger.app { "album.rename.failed type=${error.javaClass.simpleName}" }
                _albumRenameError.value = AlbumNameError.Failed
            }
        }
    }

    fun clearAlbumRenameError() {
        _albumRenameError.value = null
    }

    fun deleteAlbum(albumId: Long, onDeleted: () -> Unit) {
        viewModelScope.launch {
            try {
                deleteAlbumUseCase(albumId)
                onDeleted()
            } catch (e: CancellationException) {
                throw e
            } catch (error: Exception) {
                AppLogger.app { "album.delete.failed type=${error.javaClass.simpleName}" }
            }
        }
    }

    fun openAlbum(albumId: Long) {
        openedAlbumId.value = albumId
    }

    fun closeAlbum() {
        openedAlbumId.value = null
    }

    fun addMemesToAlbum(albumId: Long, memeIds: Set<Long>, onAdded: () -> Unit) {
        if (memeIds.isEmpty()) return
        viewModelScope.launch {
            try {
                addMemes(albumId, memeIds)
                onAdded()
            } catch (e: CancellationException) {
                throw e
            } catch (error: Exception) {
                AppLogger.app { "album.memes.add.failed type=${error.javaClass.simpleName}" }
            }
        }
    }

    fun removeMemesFromAlbum(albumId: Long, memeIds: Set<Long>, onRemoved: () -> Unit = {}) {
        if (memeIds.isEmpty()) return
        viewModelScope.launch {
            try {
                removeMemesFromAlbumUseCase(albumId, memeIds)
                onRemoved()
            } catch (e: CancellationException) {
                throw e
            } catch (error: Exception) {
                AppLogger.app { "album.memes.remove.failed type=${error.javaClass.simpleName}" }
            }
        }
    }

    fun recordSearchCopy(searchId: String, meme: Meme, rank: Int, impressionAtMs: Long) {
        recordSearchAction(searchId, meme, rank, impressionAtMs, "copy")
    }

    fun recordSearchShare(searchId: String, meme: Meme, rank: Int, impressionAtMs: Long) {
        recordSearchAction(searchId, meme, rank, impressionAtMs, "share")
    }

    fun recordSearchFavorite(searchId: String, meme: Meme, rank: Int, impressionAtMs: Long) {
        recordSearchAction(searchId, meme, rank, impressionAtMs, "favorite")
    }

    private fun recordSearchAction(
        searchId: String,
        meme: Meme,
        rank: Int,
        impressionAtMs: Long,
        actionType: String,
    ) {
        viewModelScope.launch {
            searchActionLog.record(
                searchId = searchId,
                actionType = actionType,
                impressionAtMs = impressionAtMs,
                fileHash = meme.contentHash,
                rank = rank,
            )
        }
    }
}

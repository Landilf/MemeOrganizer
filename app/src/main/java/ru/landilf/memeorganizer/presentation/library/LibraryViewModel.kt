package ru.landilf.memeorganizer.presentation.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.data.indexing.ActiveIndexingStages
import ru.landilf.memeorganizer.data.indexing.IndexingEstimateSource
import ru.landilf.memeorganizer.data.logging.SearchActionLogWriter
import ru.landilf.memeorganizer.data.ml.LocalModelInstaller
import ru.landilf.memeorganizer.data.update.UpdateHistoryStore
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.model.meme.MemeMediaType
import ru.landilf.memeorganizer.domain.repository.MediaIndexingRepository
import ru.landilf.memeorganizer.domain.repository.MemeDetailsRepository
import ru.landilf.memeorganizer.domain.repository.MemeExportRepository
import ru.landilf.memeorganizer.domain.repository.MemeThumbnailRepository
import ru.landilf.memeorganizer.domain.repository.ShareUsageRepository
import ru.landilf.memeorganizer.domain.usecase.album.AddMemesToAlbumUseCase
import ru.landilf.memeorganizer.domain.usecase.album.CreateAlbumUseCase
import ru.landilf.memeorganizer.domain.usecase.album.DeleteAlbumUseCase
import ru.landilf.memeorganizer.domain.usecase.album.EditAlbumUseCase
import ru.landilf.memeorganizer.domain.usecase.album.ObserveAlbumMemesUseCase
import ru.landilf.memeorganizer.domain.usecase.album.ObserveAlbumsUseCase
import ru.landilf.memeorganizer.domain.usecase.album.RemoveMemesFromAlbumUseCase
import ru.landilf.memeorganizer.domain.usecase.meme.MarkMemeUsedUseCase
import ru.landilf.memeorganizer.domain.usecase.meme.ObserveMemesUseCase
import ru.landilf.memeorganizer.domain.usecase.meme.SaveMemeDetailsUseCase
import ru.landilf.memeorganizer.domain.usecase.meme.SetMemeFavoriteUseCase

@HiltViewModel
class LibraryViewModel
@Inject
constructor(
    observeMemes: ObserveMemesUseCase,
    observeAlbums: ObserveAlbumsUseCase,
    private val observeAlbumMemes: ObserveAlbumMemesUseCase,
    private val detailsRepository: MemeDetailsRepository,
    saveDetails: SaveMemeDetailsUseCase,
    private val setMemeFavorite: SetMemeFavoriteUseCase,
    private val recordMemeUsage: MarkMemeUsedUseCase,
    createNewAlbum: CreateAlbumUseCase,
    addMemes: AddMemesToAlbumUseCase,
    editAlbumUseCase: EditAlbumUseCase,
    deleteAlbumUseCase: DeleteAlbumUseCase,
    removeMemesFromAlbumUseCase: RemoveMemesFromAlbumUseCase,
    private val memeExportRepository: MemeExportRepository,
    mediaIndexingRepository: MediaIndexingRepository,
    private val memeThumbnailRepository: MemeThumbnailRepository,
    private val searchActionLog: SearchActionLogWriter,
    private val modelInstaller: LocalModelInstaller,
    activeIndexingStages: ActiveIndexingStages,
    indexingEstimateSource: IndexingEstimateSource,
    updateHistory: UpdateHistoryStore,
    private val shareUsage: ShareUsageRepository,
) : ViewModel() {
    init {
        viewModelScope.launch { memeThumbnailRepository.scheduleMissing() }
        viewModelScope.launch { modelInstaller.activePackage() }
    }

    suspend fun sharePreferences() = shareUsage.preferences()

    suspend fun saveShareTypes(packageName: String, types: Set<MemeMediaType>) =
        shareUsage.saveFileTypes(packageName, types)

    suspend fun setShareActionVisible(action: String, visible: Boolean) =
        shareUsage.setActionVisible(action, visible)

    fun recordShareTarget(packageName: String) {
        viewModelScope.launch { shareUsage.record(packageName) }
    }

    val modelAvailable = modelInstaller.modelAvailable
    val memes: StateFlow<List<Meme>?> =
        observeMemes().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), null)
    val tags =
        detailsRepository
            .observeTags()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), emptyList())
    private val _deleteError = MutableStateFlow(false)
    val deleteError = _deleteError.asStateFlow()

    private val actionErrors = Channel<Int>(Channel.BUFFERED)
    val errors = actionErrors.receiveAsFlow()

    private val albumManager =
        LibraryAlbums(
            viewModelScope,
            observeAlbums,
            observeAlbumMemes,
            createNewAlbum,
            addMemes,
            editAlbumUseCase,
            deleteAlbumUseCase,
            removeMemesFromAlbumUseCase,
            reportError = { actionErrors.trySend(it) },
        )
    val albums = albumManager.albums
    val albumMemes = albumManager.albumMemes
    val creatingAlbum = albumManager.creatingAlbum
    val albumCreationError = albumManager.albumCreationError
    val albumEditError = albumManager.albumEditError

    fun createAlbum(
        name: String,
        memeIds: Set<Long>,
        hideFromHome: Boolean,
        onCreated: () -> Unit,
    ) = albumManager.createAlbum(name, memeIds, hideFromHome, onCreated)

    fun clearAlbumCreationError() = albumManager.clearAlbumCreationError()

    fun editAlbum(albumId: Long, name: String, hideFromHome: Boolean, onSaved: () -> Unit) =
        albumManager.editAlbum(albumId, name, hideFromHome, onSaved)

    fun clearAlbumEditError() = albumManager.clearAlbumEditError()

    fun observeMemeIdsByAlbum(albumIds: Set<Long>): Flow<Map<Long, List<Long>>> =
        observeAlbumMemes.idsByAlbum(albumIds)

    fun deleteAlbums(albumIds: Set<Long>, onDeleted: () -> Unit) =
        albumManager.deleteAlbums(albumIds, onDeleted)

    fun openAlbum(albumId: Long) = albumManager.openAlbum(albumId)

    fun closeAlbum() = albumManager.closeAlbum()

    fun addMemesToAlbum(albumId: Long, memeIds: Set<Long>, onAdded: () -> Unit) =
        albumManager.addMemesToAlbum(albumId, memeIds, onAdded)

    fun removeMemesFromAlbum(albumId: Long, memeIds: Set<Long>, onRemoved: () -> Unit = {}) =
        albumManager.removeMemesFromAlbum(albumId, memeIds, onRemoved)

    private val indexing =
        LibraryIndexing(
            viewModelScope,
            mediaIndexingRepository,
            activeIndexingStages,
            indexingEstimateSource,
            updateHistory,
        )
    val indexingStages = indexing.indexingStages
    val indexingEstimateData = indexing.indexingEstimateData
    val indexingStatuses = indexing.indexingStatuses
    val indexingRuns = indexing.indexingRuns
    val updateRuns = indexing.updateRuns
    val indexingProgress = indexing.indexingProgress
    val indexingQueuePaused = indexing.indexingQueuePaused
    val indexingHistoryClearError = indexing.indexingHistoryClearError
    val manualIndexingInProgress = indexing.manualIndexingInProgress
    val indexingFailure = indexing.indexingFailure

    fun clearIndexingHistory() = indexing.clearIndexingHistory()

    fun dismissIndexingHistoryClearError() = indexing.dismissIndexingHistoryClearError()

    fun scheduleManualIndexing(
        memeIds: List<Long>,
        onScheduled: (Int) -> Unit,
        onError: () -> Unit,
    ) = indexing.scheduleManualIndexing(memeIds, onScheduled, onError)

    fun pauseIndexingQueue() = indexing.pauseIndexingQueue()

    fun resumeIndexingQueue() = indexing.resumeIndexingQueue()

    fun cancelIndexingQueue() = indexing.cancelIndexingQueue()

    fun openIndexingFailure(memeId: Long) = indexing.openIndexingFailure(memeId)

    fun dismissIndexingFailure() = indexing.dismissIndexingFailure()

    fun retryIndexingFailure() = indexing.retryIndexingFailure()

    private val editor =
        MemeEditor(viewModelScope, detailsRepository, saveDetails, mediaIndexingRepository)
    val edit = editor.edit

    fun openEditor(id: Long) = editor.openEditor(id)

    fun updateDescription(value: String) = editor.updateDescription(value)

    fun updateTags(value: List<String>) = editor.updateTags(value)

    fun closeEditor() = editor.closeEditor()

    fun saveEditor() = editor.saveEditor()

    fun delete(ids: Set<Long>, toTrash: Boolean = false, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                detailsRepository.delete(ids, toTrash)
                onSuccess()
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
                actionErrors.trySend(R.string.library_favorite_error)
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
                markMemeUsed(meme.id)
                onSuccess()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AppLogger.app { "media.export.failed type=${error.javaClass.simpleName}" }
                onFailure()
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

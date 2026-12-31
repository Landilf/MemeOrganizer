package ru.landilf.memeorganizer.presentation.library

import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.domain.model.album.Album
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.usecase.album.AddMemesToAlbumUseCase
import ru.landilf.memeorganizer.domain.usecase.album.CreateAlbumUseCase
import ru.landilf.memeorganizer.domain.usecase.album.DeleteAlbumUseCase
import ru.landilf.memeorganizer.domain.usecase.album.EditAlbumUseCase
import ru.landilf.memeorganizer.domain.usecase.album.ObserveAlbumMemesUseCase
import ru.landilf.memeorganizer.domain.usecase.album.ObserveAlbumsUseCase
import ru.landilf.memeorganizer.domain.usecase.album.RemoveMemesFromAlbumUseCase

enum class AlbumNameError {
    EmptyName,
    Duplicate,
    Failed,
}

data class AlbumMemesState(val albumId: Long? = null, val memes: List<Meme>? = null)

@OptIn(ExperimentalCoroutinesApi::class)
internal class LibraryAlbums(
    private val scope: CoroutineScope,
    observeAlbums: ObserveAlbumsUseCase,
    observeAlbumMemes: ObserveAlbumMemesUseCase,
    private val createNewAlbum: CreateAlbumUseCase,
    private val addMemes: AddMemesToAlbumUseCase,
    private val editAlbumUseCase: EditAlbumUseCase,
    private val deleteAlbumUseCase: DeleteAlbumUseCase,
    private val removeMemesFromAlbumUseCase: RemoveMemesFromAlbumUseCase,
    private val reportError: (Int) -> Unit,
) {
    val albums: StateFlow<List<Album>?> =
        observeAlbums().stateIn(scope, SharingStarted.WhileSubscribed(5.seconds), null)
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
            .stateIn(scope, SharingStarted.WhileSubscribed(5.seconds), AlbumMemesState())
    private val _creatingAlbum = MutableStateFlow(false)
    val creatingAlbum = _creatingAlbum.asStateFlow()
    private val _albumCreationError = MutableStateFlow<AlbumNameError?>(null)
    val albumCreationError = _albumCreationError.asStateFlow()
    private val _albumEditError = MutableStateFlow<AlbumNameError?>(null)
    val albumEditError = _albumEditError.asStateFlow()

    fun createAlbum(
        name: String,
        memeIds: Set<Long>,
        hideFromHome: Boolean,
        onCreated: () -> Unit,
    ) {
        if (!_creatingAlbum.compareAndSet(false, true)) return
        _albumCreationError.value = null
        scope.launch {
            try {
                if (createNewAlbum(name, memeIds, hideFromHome)) onCreated()
                else _albumCreationError.value = AlbumNameError.Duplicate
            } catch (e: IllegalArgumentException) {
                _albumCreationError.value = AlbumNameError.EmptyName
            } catch (e: CancellationException) {
                throw e
            } catch (error: Exception) {
                AppLogger.app { "album.create.failed type=${error.javaClass.simpleName}" }
                _albumCreationError.value = AlbumNameError.Failed
            } finally {
                _creatingAlbum.value = false
            }
        }
    }

    fun clearAlbumCreationError() {
        _albumCreationError.value = null
    }

    fun editAlbum(albumId: Long, name: String, hideFromHome: Boolean, onSaved: () -> Unit) {
        _albumEditError.value = null
        scope.launch {
            try {
                if (editAlbumUseCase(albumId, name, hideFromHome)) {
                    onSaved()
                } else {
                    _albumEditError.value = AlbumNameError.Duplicate
                }
            } catch (e: IllegalArgumentException) {
                _albumEditError.value = AlbumNameError.EmptyName
            } catch (e: CancellationException) {
                throw e
            } catch (error: Exception) {
                AppLogger.app { "album.edit.failed type=${error.javaClass.simpleName}" }
                _albumEditError.value = AlbumNameError.Failed
            }
        }
    }

    fun clearAlbumEditError() {
        _albumEditError.value = null
    }

    fun deleteAlbums(albumIds: Set<Long>, onDeleted: () -> Unit) {
        scope.launch {
            try {
                deleteAlbumUseCase(albumIds)
                onDeleted()
            } catch (e: CancellationException) {
                throw e
            } catch (error: Exception) {
                AppLogger.app { "album.delete.failed type=${error.javaClass.simpleName}" }
                reportError(R.string.library_album_delete_error)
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
        scope.launch {
            try {
                addMemes(albumId, memeIds)
                onAdded()
            } catch (e: CancellationException) {
                throw e
            } catch (error: Exception) {
                AppLogger.app { "album.memes.add.failed type=${error.javaClass.simpleName}" }
                reportError(R.string.library_album_add_error)
            }
        }
    }

    fun removeMemesFromAlbum(albumId: Long, memeIds: Set<Long>, onRemoved: () -> Unit = {}) {
        if (memeIds.isEmpty()) return
        scope.launch {
            try {
                removeMemesFromAlbumUseCase(albumId, memeIds)
                onRemoved()
            } catch (e: CancellationException) {
                throw e
            } catch (error: Exception) {
                AppLogger.app { "album.memes.remove.failed type=${error.javaClass.simpleName}" }
                reportError(R.string.library_album_remove_error)
            }
        }
    }
}

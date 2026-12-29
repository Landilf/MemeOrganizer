package ru.landilf.memeorganizer.presentation.media

import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.importing.MediaItem
import ru.landilf.memeorganizer.domain.model.importing.Original
import ru.landilf.memeorganizer.domain.repository.DeviceMediaRepository
import ru.landilf.memeorganizer.domain.repository.MemeExportRepository
import ru.landilf.memeorganizer.domain.repository.TrashRepository

internal enum class BrowserMode(val route: String, val title: Int) {
    Gallery("gallery", R.string.library_import_gallery),
    Originals("originals", R.string.originals_title),
    Trash("trash", R.string.trash_title),
}

@HiltViewModel
internal class MediaBrowserViewModel
@Inject
constructor(
    private val media: DeviceMediaRepository,
    private val trash: TrashRepository,
    private val exporter: MemeExportRepository,
) : ViewModel() {
    private val loadedItems = mutableStateListOf<MediaItem>()
    val items: List<MediaItem>
        get() = loadedItems.toList()

    var selected by mutableStateOf(mutableStateMapOf<String, MediaItem>())
        private set

    var selectedAlbums by mutableStateOf(emptySet<String>())
        private set

    private var selecting: Job? = null

    fun clearSelection() {
        selecting?.cancel()
        selectedAlbums = emptySet()
        selected.clear()
    }

    fun selectGroup(album: String?, toggle: Boolean = false): Job? {
        if (busy) return null
        if (toggle) {
            if (
                album == null ||
                    folder != null ||
                    (selected.isNotEmpty() && selectedAlbums.isEmpty())
            )
                return null
        } else if (selectedAlbums.isNotEmpty() || album != folder?.album) return null
        val removing = toggle && album in selectedAlbums
        busy = true
        val previous = selected.toMap()
        selecting =
            viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    selected =
                        withContext(Dispatchers.IO) {
                            val result = previous.toMutableMap()
                            if (removing) {
                                result.values.removeAll { it.album == album }
                            } else {
                                media.browse(album = album) { page, _, _ ->
                                    page.associateByTo(result) { it.uri }
                                }
                            }
                            mutableStateMapOf<String, MediaItem>().apply { putAll(result) }
                        }
                    if (toggle && album != null) {
                        selectedAlbums =
                            when {
                                removing -> selectedAlbums - album
                                selected.size > previous.size -> selectedAlbums + album
                                else -> selectedAlbums
                            }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    notice = R.string.media_unavailable
                } finally {
                    busy = false
                }
            }
        return selecting
    }

    var originals by mutableStateOf<List<Original>?>(null)
    var exportId: Long? = null
    var loading by mutableStateOf(true)
    var busy by mutableStateOf(false)
    var more by mutableStateOf(false)
    var skipped by mutableIntStateOf(0)
    var error by mutableStateOf(false)
    var notice by mutableIntStateOf(0)
    var folder by mutableStateOf<MediaItem?>(null)
    private var reading: Job? = null
    private var next = Channel<Unit>(Channel.CONFLATED)

    suspend fun readAlbumCovers(): List<MediaItem> =
        withContext(Dispatchers.IO) {
            val rows = mutableListOf<MediaItem>()
            media.browse(albumsOnly = true) { page, _, _ -> rows.addAll(page) }
            rows
        }

    fun load(mode: BrowserMode) {
        reading?.cancel()
        error = false
        loading = true
        more = false
        skipped = 0
        loadedItems.clear()
        val pages = Channel<Unit>(Channel.CONFLATED)
        next = pages
        val group = folder?.album
        reading =
            viewModelScope.launch {
                try {
                    if (mode == BrowserMode.Trash) {
                        trash.observeTrash().collect { rows ->
                            loadedItems.clear()
                            loadedItems.addAll(rows)
                            selected.keys.retainAll(rows.mapTo(hashSetOf()) { it.uri })
                            loading = false
                        }
                    } else
                        withContext(Dispatchers.IO) {
                            media.browse(album = group, scan = mode == BrowserMode.Originals) {
                                page,
                                last,
                                missed ->
                                withContext(Dispatchers.Main) {
                                    loadedItems.addAll(page)
                                    more = !last
                                    skipped = missed
                                    loading = false
                                }
                                if (!last) pages.receive()
                            }
                        }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    error = true
                    loading = false
                    more = false
                }
            }
    }

    fun nextPage() {
        next.trySend(Unit)
    }

    fun toggle(item: MediaItem) {
        if (busy || selectedAlbums.isNotEmpty() || item !in items) return
        if (selected.remove(item.uri) == null) selected[item.uri] = item
    }

    fun trashAction(purge: Boolean) {
        val ids = selected.values.mapNotNull { it.trashId }.toSet()
        execute {
            if (purge) trash.purge(ids) else trash.restore(ids)
            selected.clear()
        }
    }

    fun export(uri: Uri) {
        val id = exportId ?: return
        execute {
            exporter.export(checkNotNull(trash.getTrashed(id)), uri)
            notice = R.string.library_export_success
        }
    }

    private fun execute(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                notice = R.string.trash_error
            } finally {
                busy = false
            }
        }
    }

    fun finished(deleted: Set<Uri>) {
        originals = null
        selected.clear()
        val sources = deleted.mapTo(hashSetOf()) { it.toString() }
        loadedItems.removeAll { it.uri in sources }
    }
}

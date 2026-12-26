package ru.landilf.memeorganizer.presentation.media

import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.data.media.DeviceMedia
import ru.landilf.memeorganizer.data.media.MediaItem
import ru.landilf.memeorganizer.data.storage.dao.MemeDao
import ru.landilf.memeorganizer.data.storage.mappers.meme.MemeStorageMapper
import ru.landilf.memeorganizer.data.storage.repository.MemeDetailsRepositoryImpl
import ru.landilf.memeorganizer.domain.model.importing.Original
import ru.landilf.memeorganizer.domain.repository.MemeExportRepository

internal enum class BrowserMode(val route: String, val title: Int) {
    Gallery("gallery", R.string.library_import_gallery),
    Originals("originals", R.string.originals_title),
    Trash("trash", R.string.trash_title),
}

@HiltViewModel
internal class MediaBrowserViewModel @Inject constructor(
    private val media: DeviceMedia,
    private val memes: MemeDao,
    private val details: MemeDetailsRepositoryImpl,
    private val mapper: MemeStorageMapper,
    private val exporter: MemeExportRepository,
) : ViewModel() {
    var items by mutableStateOf(emptyList<MediaItem>())
        private set
    val selected = mutableStateMapOf<Uri, MediaItem>()
    var originals by mutableStateOf<List<Original>?>(null)
    var exportId: Long? = null
    var loading by mutableStateOf(true)
    var busy by mutableStateOf(false)
    var more by mutableStateOf(false)
    var skipped by mutableIntStateOf(0)
    var error by mutableStateOf(false)
    var notice by mutableIntStateOf(0)
    var albums by mutableStateOf(false)
    var folder by mutableStateOf<MediaItem?>(null)
    private var reading: Job? = null
    private var next = Channel<Unit>(Channel.CONFLATED)

    fun load(mode: BrowserMode) {
        reading?.cancel()
        error = false
        loading = true
        more = false
        skipped = 0
        items = emptyList()
        val pages = Channel<Unit>(Channel.CONFLATED)
        next = pages
        val group = folder?.album
        val covers = albums && group == null
        reading = viewModelScope.launch {
            try {
                if (mode == BrowserMode.Trash) {
                    memes.observeTrash().map { rows -> rows.map(media::trash) }
                        .flowOn(Dispatchers.IO).collect { rows ->
                            items = rows
                            selected.keys.retainAll(rows.map { it.uri }.toSet())
                            loading = false
                        }
                } else withContext(Dispatchers.IO) {
                    media.browse(group, covers, mode == BrowserMode.Originals) { page, last, missed ->
                        withContext(Dispatchers.Main) {
                            items = items + page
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

    fun nextPage() { next.trySend(Unit) }

    fun toggle(item: MediaItem) {
        if (busy || item !in items) return
        if (selected.remove(item.uri) == null) selected[item.uri] = item
    }

    fun trashAction(purge: Boolean) {
        val ids = selected.values.mapNotNull { it.trashId }.toSet()
        execute {
            if (purge) details.purge(ids) else details.restore(ids)
            selected.clear()
        }
    }

    fun export(uri: Uri) {
        val id = exportId ?: return
        execute {
            exporter.export(mapper.toDomain(checkNotNull(memes.trashed(id))), uri)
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
        items = items.filterNot { it.uri in deleted }
    }
}

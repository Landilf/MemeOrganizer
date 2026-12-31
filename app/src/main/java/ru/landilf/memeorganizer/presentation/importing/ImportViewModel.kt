package ru.landilf.memeorganizer.presentation.importing

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.domain.model.importing.ImportResult
import ru.landilf.memeorganizer.domain.model.importing.ImportSource
import ru.landilf.memeorganizer.domain.model.importing.Original
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.model.meme.MemeDetails
import ru.landilf.memeorganizer.domain.repository.ImportGrants
import ru.landilf.memeorganizer.domain.repository.MediaIndexingRepository
import ru.landilf.memeorganizer.domain.repository.MemeDetailsRepository
import ru.landilf.memeorganizer.domain.usecase.meme.ImportMemesUseCase
import ru.landilf.memeorganizer.domain.usecase.meme.SaveMemeDetailsUseCase

private const val MAX_SAVED_UTF16_UNITS = 64 * 1024

data class ImportUiState(
    val sources: List<String> = emptyList(),
    val selected: Set<String> = emptySet(),
    val importing: Boolean = false,
    val completed: Int = 0,
    val total: Int = 0,
    val summary: ImportSummary? = null,
    val detailsBySource: Map<String, MemeDetails> = emptyMap(),
)

sealed interface ImportSummary {
    data class Completed(
        val imported: Int,
        val duplicates: Int,
        val failed: Int,
        val trashed: Int = 0,
        val originals: List<Original> = emptyList(),
        val unsupported: Int = 0,
        val detailsConflict: Boolean = false,
    ) : ImportSummary

    data object DraftUnavailable : ImportSummary

    data class Interrupted(val imported: Int, val queueFailed: Boolean = false) : ImportSummary
}

@HiltViewModel
class ImportViewModel
@Inject
constructor(
    private val importMemes: ImportMemesUseCase,
    private val detailsRepository: MemeDetailsRepository,
    private val saveMemeDetails: SaveMemeDetailsUseCase,
    private val mediaIndexingRepository: MediaIndexingRepository,
    grants: ImportGrants,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {
    private val _state =
        MutableStateFlow(
            ImportUiState(
                sources = savedStateHandle["sources"] ?: emptyList(),
                summary =
                    if (savedStateHandle.get<Boolean>("oversized") == true)
                        ImportSummary.DraftUnavailable
                    else null,
                detailsBySource =
                    savedStateHandle.get<ArrayList<String>>("draftKeys").orEmpty().associateWith {
                        key ->
                        val values = savedStateHandle.get<ArrayList<String>>("draft:$key").orEmpty()
                        MemeDetails(values.firstOrNull().orEmpty(), values.drop(1))
                    },
            )
        )
    val state = _state.asStateFlow()
    val tags =
        detailsRepository
            .observeTags()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), emptyList())

    // Only explicit picks in this session qualify. Shares and restored drafts are read-only.
    private var picked = emptySet<String>()

    private val requestedGrants = MutableStateFlow(emptySet<String>())

    init {
        // Serialize changes across rotations and skip obsolete batches.
        viewModelScope.launch { requestedGrants.collect { grants.retain(it) } }
    }

    private fun Meme.retryKey() = "$id:$contentHash"

    private val pendingDetails =
        _state.value.detailsBySource.keys
            .mapNotNull { source ->
                savedStateHandle.get<String>("retry:$source")?.let { source to it }
            }
            .toMap()
            .toMutableMap()

    private fun draftUnits(source: String, draft: MemeDetails): Long =
        2L * source.length +
            64 +
            draft.description.length +
            draft.tags.sumOf { it.length + 8L } +
            (pendingDetails[source]?.let { source.length + it.length + 16 } ?: 0)

    private fun savedUnits(sources: List<String>) =
        sources.sumOf { source ->
            source.length +
                8L +
                (_state.value.detailsBySource[source]?.let { draftUnits(source, it) } ?: 0L)
        }

    private var units = savedUnits(_state.value.sources)

    private fun saveDraft(source: String, draft: MemeDetails) {
        savedStateHandle["draft:$source"] = ArrayList(listOf(draft.description) + draft.tags)
        pendingDetails[source]?.let { savedStateHandle["retry:$source"] = it }
            ?: savedStateHandle.remove<String>("retry:$source")
    }

    fun setSources(
        sources: List<String>,
        explicitPick: Boolean = false,
        persistAccess: Boolean = false,
    ) {
        if (persistAccess) requestedGrants.value += sources
        picked = if (explicitPick) sources.toSet() else emptySet()
        if (_state.value.importing) {
            val combined = (_state.value.sources + sources).distinct()
            persistSources(combined)
            _state.update { it.copy(sources = combined) }
            return
        }
        val unique = sources.toCollection(linkedSetOf())
        val batch = unique.toList()
        persistSources(batch)
        _state.value =
            ImportUiState(
                sources = batch,
                detailsBySource = _state.value.detailsBySource.filterKeys { it in unique },
            )
    }

    // SavedState shares the activity transaction with navigation and every other screen.
    // Keep oversized selections in the ViewModel, never restore a truncated batch.
    private fun persistSources(sources: List<String>, originals: List<Original> = emptyList()) {
        if (requestedGrants.value.isNotEmpty()) {
            val needed = sources.toHashSet()
            originals.mapTo(needed) { it.source }
            requestedGrants.value = requestedGrants.value.intersect(needed)
        }
        val details = _state.value.detailsBySource
        val keys = sources.filterTo(linkedSetOf()) { it in details }
        pendingDetails.keys.retainAll(keys)
        units = savedUnits(sources)
        val oversized = units > MAX_SAVED_UTF16_UNITS
        val keep = if (oversized) emptySet() else keys
        savedStateHandle.get<ArrayList<String>>("draftKeys").orEmpty().forEach {
            if (it !in keep) {
                savedStateHandle.remove<ArrayList<String>>("draft:$it")
                savedStateHandle.remove<String>("retry:$it")
            }
        }
        savedStateHandle["oversized"] = oversized
        savedStateHandle["sources"] = if (oversized) arrayListOf<String>() else ArrayList(sources)
        savedStateHandle["draftKeys"] = ArrayList(keep)
        keep.forEach { saveDraft(it, details.getValue(it)) }
    }

    fun toggle(source: String) =
        _state.update {
            it.copy(
                selected = if (source in it.selected) it.selected - source else it.selected + source
            )
        }

    fun clearSelection() = _state.update { it.copy(selected = emptySet()) }

    fun selectAll() = _state.update { it.copy(selected = it.sources.toSet()) }

    fun remove(sources: Set<String>) {
        if (_state.value.importing) return
        val remaining = _state.value.sources.filterNot { it in sources }
        persistSources(remaining)
        _state.update {
            it.copy(
                sources = remaining,
                selected = emptySet(),
                detailsBySource = it.detailsBySource.filterKeys { source -> source !in sources },
            )
        }
    }

    fun updateDetails(source: String, details: MemeDetails) {
        val current = _state.value
        val old = current.detailsBySource[source]
        if (current.importing || old == details || (old == null && source !in current.sources))
            return
        _state.update { it.copy(detailsBySource = it.detailsBySource + (source to details)) }
        val wasOversized = units > MAX_SAVED_UTF16_UNITS
        units += draftUnits(source, details) - (old?.let { draftUnits(source, it) } ?: 0L)
        if (wasOversized != (units > MAX_SAVED_UTF16_UNITS)) {
            persistSources(current.sources)
        } else if (!wasOversized) {
            if (old == null) {
                savedStateHandle["draftKeys"] = ArrayList(_state.value.detailsBySource.keys)
            }
            saveDraft(source, details)
        }
    }

    private suspend fun retryDetails(source: String, duplicate: ImportResult.Duplicate): Boolean {
        val key = pendingDetails[source] ?: return true
        val meme = duplicate.existingMeme
        if (duplicate.inTrash || meme.retryKey() != key) return false
        val draft = _state.value.detailsBySource.getValue(source)
        val existing = detailsRepository.load(meme.id)
        if (existing == draft.copy(tags = draft.tags.map(String::trim))) return true
        if (existing.description.isNotBlank() || existing.tags.isNotEmpty()) return false
        saveMemeDetails(meme.id, draft)
        return true
    }

    fun clearSummary() {
        requestedGrants.value = requestedGrants.value.intersect(_state.value.sources.toSet())
        if (_state.value.summary == ImportSummary.DraftUnavailable)
            savedStateHandle["oversized"] = false
        _state.update { it.copy(summary = null) }
    }

    fun startImport(deleteOriginals: Boolean = false) {
        if (_state.value.importing || _state.value.sources.isEmpty()) return
        val sources = _state.value.sources.map(::ImportSource)
        val eligible = picked
        _state.update { it.copy(importing = true, completed = 0, total = sources.size) }
        viewModelScope.launch {
            var imported = 0
            var duplicates = 0
            var trashed = 0
            val originals = mutableListOf<Original>()
            var failed = 0
            var detailsConflict = false
            val importedMemeIds = mutableListOf<Long>()
            var indexingQueued = false
            val remaining = sources.mapTo(linkedSetOf()) { it.identifier }
            suspend fun enqueueImportedMemes() {
                if (!indexingQueued && importedMemeIds.isNotEmpty()) {
                    mediaIndexingRepository.enqueueAll(importedMemeIds)
                    indexingQueued = true
                }
            }
            val summary =
                try {
                    importMemes(sources).collect { progress ->
                        val result = progress.latestResult
                        when (result) {
                            is ImportResult.Imported -> {
                                imported++
                                importedMemeIds += result.meme.id
                                progress.latestSource?.identifier?.let { source ->
                                    val details = _state.value.detailsBySource[source]
                                    if (
                                        details != null &&
                                            (details.description.isNotBlank() ||
                                                details.tags.isNotEmpty())
                                    ) {
                                        pendingDetails[source] = result.meme.retryKey()
                                        saveMemeDetails(result.meme.id, details)
                                        pendingDetails.remove(source)
                                    }
                                    if (deleteOriginals && source in eligible)
                                        originals.add(Original(source, result.meme.contentHash))
                                    remaining.remove(source)
                                }
                            }

                            is ImportResult.Duplicate -> {
                                val source = checkNotNull(progress.latestSource).identifier
                                if (retryDetails(source, result)) {
                                    if (pendingDetails.remove(source) != null)
                                        importedMemeIds += result.existingMeme.id
                                    duplicates++
                                    if (result.inTrash) trashed++
                                    remaining.remove(source)
                                } else {
                                    failed++
                                    detailsConflict = true
                                }
                            }

                            is ImportResult.Failed -> failed++
                            null -> Unit
                        }
                        _state.update { it.copy(completed = progress.completed) }
                    }
                    enqueueImportedMemes()
                    ImportSummary.Completed(
                        imported,
                        duplicates,
                        failed,
                        trashed,
                        originals,
                        if (deleteOriginals) imported - originals.size else 0,
                        detailsConflict,
                    )
                } catch (exception: kotlinx.coroutines.CancellationException) {
                    throw exception
                } catch (_: Exception) {
                    val queueFailed =
                        try {
                            enqueueImportedMemes()
                            false
                        } catch (exception: kotlinx.coroutines.CancellationException) {
                            throw exception
                        } catch (_: Exception) {
                            true
                        }
                    ImportSummary.Interrupted(imported, queueFailed)
                }
            remaining.addAll(_state.value.sources.drop(sources.size))
            val pending = remaining.toList()
            persistSources(pending, (summary as? ImportSummary.Completed)?.originals.orEmpty())
            _state.update {
                it.copy(
                    importing = false,
                    sources = pending,
                    selected = emptySet(),
                    detailsBySource =
                        it.detailsBySource.filterKeys { source -> source in remaining },
                    summary = summary,
                )
            }
        }
    }
}

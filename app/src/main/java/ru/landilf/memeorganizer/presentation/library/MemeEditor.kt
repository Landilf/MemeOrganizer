package ru.landilf.memeorganizer.presentation.library

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.domain.model.meme.MemeDetails
import ru.landilf.memeorganizer.domain.repository.MediaIndexingRepository
import ru.landilf.memeorganizer.domain.repository.MemeDetailsRepository
import ru.landilf.memeorganizer.domain.usecase.meme.SaveMemeDetailsUseCase

data class EditState(
    val memeId: Long,
    val description: String = "",
    val tags: List<String> = emptyList(),
    val original: MemeDetails? = null,
    val loading: Boolean = true,
    val saving: Boolean = false,
    val error: Boolean = false,
)

internal class MemeEditor(
    private val scope: CoroutineScope,
    private val detailsRepository: MemeDetailsRepository,
    private val saveDetails: SaveMemeDetailsUseCase,
    private val mediaIndexingRepository: MediaIndexingRepository,
) {
    private val _edit = MutableStateFlow<EditState?>(null)
    val edit = _edit.asStateFlow()

    fun openEditor(id: Long) {
        _edit.value = EditState(id)
        scope.launch {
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
        scope.launch {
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
}

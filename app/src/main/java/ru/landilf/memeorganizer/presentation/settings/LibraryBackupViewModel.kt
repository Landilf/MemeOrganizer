package ru.landilf.memeorganizer.presentation.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.domain.model.backup.LibraryBackupSummary
import ru.landilf.memeorganizer.domain.model.backup.LibraryRestoreSummary
import ru.landilf.memeorganizer.domain.model.backup.RestorePreview
import ru.landilf.memeorganizer.domain.repository.LibraryBackupRepository

sealed interface LibraryBackupStatus {
    data object Idle : LibraryBackupStatus

    data object Creating : LibraryBackupStatus

    data class CreateSuccess(val summary: LibraryBackupSummary) : LibraryBackupStatus

    data object CreateError : LibraryBackupStatus

    data object Restoring : LibraryBackupStatus

    data object Inspecting : LibraryBackupStatus

    data class Preview(val source: Uri, val info: RestorePreview) : LibraryBackupStatus

    data class RestoreSuccess(val summary: LibraryRestoreSummary, val merge: Boolean) :
        LibraryBackupStatus

    data object RestoreError : LibraryBackupStatus
}

@HiltViewModel
class LibraryBackupViewModel
@Inject
constructor(
    private val repository: LibraryBackupRepository,
    private val changes: ru.landilf.memeorganizer.domain.repository.ChangeBackupScheduler,
    private val imports: ru.landilf.memeorganizer.domain.usecase.meme.ImportMemesUseCase,
) : ViewModel() {
    private val _status = MutableStateFlow<LibraryBackupStatus>(LibraryBackupStatus.Idle)
    val status = _status.asStateFlow()

    fun clearStatus() {
        _status.value = LibraryBackupStatus.Idle
    }

    suspend fun prepareManualBackupFolder() {
        try {
            repository.prepareManualBackupFolder()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            // The system picker can still save to a different location.
            AppLogger.app { "backup.folder.prepare_failed type=${error.javaClass.simpleName}" }
        }
    }

    fun create(destination: Uri) {
        if (status.value.isBusy()) return
        _status.value = LibraryBackupStatus.Creating
        viewModelScope.launch {
            try {
                imports.awaitIdle()
                _status.value = LibraryBackupStatus.CreateSuccess(repository.create(destination))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AppLogger.app { "backup.create.failed type=${error.javaClass.simpleName}" }
                _status.value = LibraryBackupStatus.CreateError
            }
        }
    }

    private val _safety = MutableStateFlow<Uri?>(null)
    val safety = _safety.asStateFlow()

    fun refreshSafety() {
        viewModelScope.launch { _safety.value = repository.safetyCopy() }
    }

    fun preview(source: Uri) {
        if (status.value.isBusy()) return
        _status.value = LibraryBackupStatus.Inspecting
        viewModelScope.launch {
            try {
                imports.awaitIdle()
                _status.value = LibraryBackupStatus.Preview(source, repository.preview(source))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _status.value = LibraryBackupStatus.RestoreError
            }
        }
    }

    fun restore(selected: LibraryBackupStatus.Preview, merge: Boolean) {
        if (status.value.isBusy()) return
        _status.value = LibraryBackupStatus.Restoring
        viewModelScope.launch {
            try {
                imports.awaitIdle()
                val result = repository.restore(selected.source, merge, selected.info)
                if (result.memeCount > 0) changes.afterChanges()
                _status.value = LibraryBackupStatus.RestoreSuccess(result, merge)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AppLogger.app { "backup.restore.failed type=${error.javaClass.simpleName}" }
                _status.value = LibraryBackupStatus.RestoreError
            } finally {
                _safety.value = repository.safetyCopy()
            }
        }
    }
}

fun LibraryBackupStatus.isBusy(): Boolean =
    this is LibraryBackupStatus.Inspecting ||
        this is LibraryBackupStatus.Creating ||
        this is LibraryBackupStatus.Restoring

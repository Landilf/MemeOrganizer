package ru.landilf.memeorganizer.presentation.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.data.backup.AutomaticBackupScheduler
import ru.landilf.memeorganizer.data.backup.ImmediateBackupStatus
import ru.landilf.memeorganizer.domain.model.settings.AppSettings
import ru.landilf.memeorganizer.domain.model.settings.AutomaticBackupPeriod
import ru.landilf.memeorganizer.domain.model.settings.BackupMode
import ru.landilf.memeorganizer.domain.model.settings.DEFAULT_BACKUP_LOCATION
import ru.landilf.memeorganizer.domain.model.settings.DEFAULT_BACKUP_PATH
import ru.landilf.memeorganizer.domain.repository.AppSettingsRepository

@HiltViewModel
class AutomaticBackupViewModel
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val settingsRepository: AppSettingsRepository,
    private val scheduler: AutomaticBackupScheduler,
) : ViewModel() {
    val settings =
        settingsRepository
            .observeSettings()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), AppSettings())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    internal val automaticStatus =
        settings
            .map { it.backupMode }
            .distinctUntilChanged()
            .flatMapLatest { mode ->
                scheduler.automaticStatus(mode).catch { error ->
                    AppLogger.app { "backup.status.failed type=${error.javaClass.simpleName}" }
                    emit(null)
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), null)

    private val _notice = MutableStateFlow<AutomaticBackupNotice?>(null)
    val notice = _notice.asStateFlow()

    private val _runStatus = MutableStateFlow<ImmediateBackupStatus?>(null)
    internal val runStatus = _runStatus.asStateFlow()

    fun setCopies(count: Int) {
        viewModelScope.launch { settingsRepository.setBackupCopies(count) }
    }

    fun setMode(mode: BackupMode) {
        if (
            mode != BackupMode.Manual &&
                android.os.Build.VERSION.SDK_INT < 29 &&
                settings.value.automaticBackupDirectoryUri == null
        ) {
            _notice.value = AutomaticBackupNotice.DirectoryRequired
            return
        }
        viewModelScope.launch {
            _notice.value = null
            settingsRepository.setBackupMode(mode)
        }
    }

    fun useDefaultFolder() {
        viewModelScope.launch {
            settingsRepository.setAutomaticBackupDirectory(
                DEFAULT_BACKUP_LOCATION,
                DEFAULT_BACKUP_PATH,
            )
            _notice.value = AutomaticBackupNotice.DirectorySaved
        }
    }

    fun setPeriod(period: AutomaticBackupPeriod) {
        viewModelScope.launch { settingsRepository.setAutomaticBackupPeriod(period) }
    }

    private val _saving = MutableStateFlow(false)
    val saving = _saving.asStateFlow()

    fun setDirectory(uri: Uri, setup: Boolean = false) {
        if (_saving.value) return
        _saving.value = true
        _notice.value = null
        viewModelScope.launch {
            try {
                val (destination, name) =
                    withContext(Dispatchers.IO) {
                        context.contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                        )
                        val parent = requireNotNull(DocumentFile.fromTreeUri(context, uri))
                        check(parent.isDirectory && parent.canWrite())
                        if (setup) {
                            val folder =
                                nextBackupFolder(parent.listFiles().mapNotNull { it.name }.toSet())
                            val child = requireNotNull(parent.createDirectory(folder))
                            check(child.isDirectory && child.canWrite() && child.uri != parent.uri)
                            check(DocumentFile.fromTreeUri(context, child.uri)?.uri == child.uri)
                            child.uri to listOfNotNull(parent.name, child.name).joinToString("/")
                        } else uri to (parent.name ?: uri.lastPathSegment)
                    }
                settingsRepository.setAutomaticBackupDirectory(destination.toString(), name, setup)
                _notice.value = AutomaticBackupNotice.DirectorySaved
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _notice.value = AutomaticBackupNotice.DirectoryError
            } finally {
                _saving.value = false
            }
        }
    }

    fun runNow() {
        if (_runStatus.value?.busy == true) return
        _notice.value = null
        val current = settings.value
        if (current.automaticBackupDirectoryUri == null) {
            _runStatus.value = ImmediateBackupStatus.Skipped
            return
        }
        _runStatus.value = ImmediateBackupStatus.Queued
        viewModelScope.launch {
            scheduler
                .runNow()
                .catch { error ->
                    if (error is CancellationException) throw error
                    AppLogger.app {
                        "backup.automatic.observe.failed type=${error.javaClass.simpleName}"
                    }
                    emit(ImmediateBackupStatus.Unconfirmed)
                }
                .collect { _runStatus.value = it }
        }
    }

    fun clearNotice() {
        _notice.value = null
    }
}

enum class AutomaticBackupNotice {
    DirectoryRequired,
    DirectorySaved,
    DirectoryError,
}

// A previous installation may still own the only recoverable archive.
internal fun nextBackupFolder(existing: Set<String>): String {
    val base = "MemeOrganizer"
    return generateSequence(1) { it + 1 }
        .map { if (it == 1) base else "$base ($it)" }
        .first { candidate -> existing.none { it.equals(candidate, ignoreCase = true) } }
}

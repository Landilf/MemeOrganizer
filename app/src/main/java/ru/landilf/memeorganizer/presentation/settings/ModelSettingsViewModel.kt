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
import ru.landilf.memeorganizer.data.ml.GitHubModelUpdater
import ru.landilf.memeorganizer.data.ml.IncompatibleModelException
import ru.landilf.memeorganizer.data.ml.InsufficientModelStorageException
import ru.landilf.memeorganizer.data.ml.LocalModelInstaller
import ru.landilf.memeorganizer.domain.repository.MediaIndexingRepository

enum class ModelStatus {
    Checking,
    NotInstalled,
    Installing,
    Installed,
    InsufficientStorage,
    Incompatible,
    Error,
}

@HiltViewModel
class ModelSettingsViewModel
@Inject
constructor(
    private val installer: LocalModelInstaller,
    private val updater: GitHubModelUpdater,
    private val mediaIndexingRepository: MediaIndexingRepository,
) : ViewModel() {
    private val _status = MutableStateFlow(ModelStatus.Checking)
    val status = _status.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                _status.value =
                    if (installer.activePackage() == null) ModelStatus.NotInstalled
                    else ModelStatus.Installed
            } catch (e: CancellationException) {
                throw e
            } catch (error: Exception) {
                AppLogger.mlError(error) { "model.active.failed" }
                _status.value = ModelStatus.Error
            }
        }
    }

    fun install(uri: Uri) {
        if (_status.value == ModelStatus.Installing) return
        _status.value = ModelStatus.Installing
        viewModelScope.launch {
            try {
                val model = installer.install(uri)
                updater.recordInstalledTag(model.releaseTag)
                try {
                    mediaIndexingRepository.resumePending()
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    AppLogger.mlError(error) { "media_indexing.resume.failed" }
                }
                _status.value = ModelStatus.Installed
            } catch (e: CancellationException) {
                throw e
            } catch (error: InsufficientModelStorageException) {
                AppLogger.mlError(error) { "model.install.storage_insufficient" }
                _status.value = ModelStatus.InsufficientStorage
            } catch (error: IncompatibleModelException) {
                AppLogger.mlError(error) { "model.install.incompatible" }
                _status.value = ModelStatus.Incompatible
            } catch (error: Exception) {
                AppLogger.mlError(error) { "model.install.failed" }
                _status.value = ModelStatus.Error
            }
        }
    }
}

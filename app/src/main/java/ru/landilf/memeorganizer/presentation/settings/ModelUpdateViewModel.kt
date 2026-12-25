package ru.landilf.memeorganizer.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.data.ml.GitHubModelUpdater
import ru.landilf.memeorganizer.data.ml.InsufficientModelStorageException
import ru.landilf.memeorganizer.data.ml.ModelDownloadProgress
import ru.landilf.memeorganizer.data.ml.ModelRelease
import ru.landilf.memeorganizer.data.ml.ModelUpdateCheck
import ru.landilf.memeorganizer.data.ml.ModelUpdateOfflineException
import ru.landilf.memeorganizer.domain.repository.AppSettingsRepository
import ru.landilf.memeorganizer.domain.repository.MediaIndexingRepository

enum class ModelUpdateNotice {
    None,
    UpToDate,
    Offline,
    RateLimited,
    Installed,
    InsufficientStorage,
    Incompatible,
    NetworkError,
    HttpError,
    Error,
}

data class ModelUpdateUiState(
    val checking: Boolean = false,
    val available: ModelRelease? = null,
    val progress: ModelDownloadProgress? = null,
    val resultVisible: Boolean = false,
    val httpStatus: Int? = null,
    val errorDetails: String? = null,
    val notice: ModelUpdateNotice = ModelUpdateNotice.None,
)

@HiltViewModel
class ModelUpdateViewModel
@Inject
constructor(
    private val updater: GitHubModelUpdater,
    private val mediaIndexingRepository: MediaIndexingRepository,
    private val settingsRepository: AppSettingsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(ModelUpdateUiState())
    val state = _state.asStateFlow()
    private var installJob: Job? = null

    private var checkJob: Job? = null

    fun cancelCheck() {
        checkJob?.cancel()
        checkJob = null
        _state.update { it.copy(checking = false, notice = ModelUpdateNotice.None) }
    }

    fun cancelDownload() {
        installJob?.cancel()
    }

    fun dismissResult() {
        _state.update {
            it.copy(resultVisible = false, notice = ModelUpdateNotice.None, errorDetails = null)
        }
    }

    init {
        viewModelScope.launch {
            if (settingsRepository.observeSettings().first().automaticUpdateChecksEnabled) {
                checkForUpdates(manual = false)
            }
        }
    }

    fun checkForUpdates(manual: Boolean = true) {
        if (_state.value.checking || _state.value.progress != null) return
        _state.update { it.copy(checking = true, notice = ModelUpdateNotice.None) }
        checkJob =
            viewModelScope.launch {
                try {
                    val period = settingsRepository.observeSettings().first().updateCheckPeriod
                    when (
                        val result =
                            updater.checkForUpdate(manual, period.days * 24 * 60 * 60 * 1_000)
                    ) {
                        is ModelUpdateCheck.Available ->
                            _state.update { it.copy(checking = false, available = result.release) }

                        ModelUpdateCheck.UpToDate ->
                            _state.update {
                                it.copy(
                                    checking = false,
                                    notice =
                                        if (manual) ModelUpdateNotice.UpToDate
                                        else ModelUpdateNotice.None,
                                )
                            }

                        ModelUpdateCheck.Offline ->
                            _state.update {
                                it.copy(
                                    checking = false,
                                    notice =
                                        if (manual) ModelUpdateNotice.Offline
                                        else ModelUpdateNotice.None,
                                )
                            }
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    AppLogger.mlError(error) { "update.check.failed" }
                    val notice =
                        if (
                            error is ru.landilf.memeorganizer.data.update.GitHubHttpException &&
                                error.rateLimited
                        ) {
                            ModelUpdateNotice.RateLimited
                        } else ModelUpdateNotice.Error
                    _state.update {
                        it.copy(
                            checking = false,
                            notice = if (manual) notice else ModelUpdateNotice.None,
                        )
                    }
                }
            }
    }

    fun postpone(release: ModelRelease) {
        _state.update { it.copy(available = null) }
        viewModelScope.launch { updater.dismiss(release) }
    }

    fun install(release: ModelRelease) {
        if (_state.value.progress != null) return
        _state.update {
            it.copy(
                progress = ModelDownloadProgress.Downloading(0, release.archiveSizeBytes),
                notice = ModelUpdateNotice.None,
                resultVisible = false,
                errorDetails = null,
            )
        }
        installJob =
            viewModelScope.launch {
                try {
                    updater.downloadAndInstall(release) { progress ->
                        _state.update { it.copy(progress = progress) }
                    }
                    try {
                        mediaIndexingRepository.resumePending()
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        AppLogger.mlError(error) { "media_indexing.resume.failed" }
                    }
                    _state.update {
                        it.copy(
                            available = null,
                            progress = null,
                            resultVisible = true,
                            notice = ModelUpdateNotice.Installed,
                        )
                    }
                } catch (error: CancellationException) {
                    _state.update {
                        it.copy(available = null, progress = null, notice = ModelUpdateNotice.None)
                    }
                    throw error
                } catch (error: ModelUpdateOfflineException) {
                    _state.update {
                        it.copy(
                            progress = null,
                            resultVisible = true,
                            notice = ModelUpdateNotice.Offline,
                            errorDetails = error.stackTraceToString(),
                        )
                    }
                } catch (error: InsufficientModelStorageException) {
                    AppLogger.mlError(error) { "update.install.storage_insufficient" }
                    _state.update {
                        it.copy(
                            progress = null,
                            resultVisible = true,
                            notice = ModelUpdateNotice.InsufficientStorage,
                            errorDetails = error.stackTraceToString(),
                        )
                    }
                } catch (error: ru.landilf.memeorganizer.data.ml.IncompatibleModelException) {
                    AppLogger.mlError(error) { "update.install.incompatible" }
                    _state.update {
                        it.copy(
                            progress = null,
                            resultVisible = true,
                            notice = ModelUpdateNotice.Incompatible,
                            errorDetails = error.stackTraceToString(),
                        )
                    }
                } catch (error: Exception) {
                    AppLogger.mlError(error) { "update.install.failed" }
                    val notice =
                        when (error) {
                            is ru.landilf.memeorganizer.data.ml.ModelDownloadNetworkException ->
                                ModelUpdateNotice.NetworkError
                            is ru.landilf.memeorganizer.data.update.GitHubHttpException ->
                                if (error.rateLimited) ModelUpdateNotice.RateLimited
                                else ModelUpdateNotice.HttpError
                            else -> ModelUpdateNotice.Error
                        }
                    _state.update {
                        it.copy(
                            progress = null,
                            resultVisible = true,
                            notice = notice,
                            httpStatus =
                                (error as? ru.landilf.memeorganizer.data.update.GitHubHttpException)
                                    ?.statusCode,
                            errorDetails = error.stackTraceToString(),
                        )
                    }
                }
            }
    }
}

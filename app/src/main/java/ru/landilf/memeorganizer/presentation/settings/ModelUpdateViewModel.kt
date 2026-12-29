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
import ru.landilf.memeorganizer.data.ml.ModelDownloadProgress
import ru.landilf.memeorganizer.data.ml.ModelRelease
import ru.landilf.memeorganizer.data.ml.ModelUpdateCheck
import ru.landilf.memeorganizer.domain.repository.AppSettingsRepository
import ru.landilf.memeorganizer.domain.repository.MediaIndexingRepository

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
            it.copy(
                available = null,
                resultVisible = false,
                notice = ModelUpdateNotice.None,
                errorDetails = null,
                httpStatus = null,
            )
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
                    val notice = error.modelCheckNotice()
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
                val result =
                    try {
                        updater.installModel(
                            release,
                            mediaIndexingRepository,
                            InstallSource.Update,
                        ) { progress ->
                            _state.update { it.copy(progress = progress) }
                        }
                    } catch (error: CancellationException) {
                        _state.update {
                            it.copy(
                                available = null,
                                progress = null,
                                notice = ModelUpdateNotice.None,
                            )
                        }
                        throw error
                    }
                _state.update {
                    it.copy(
                        available = release.takeIf { result.notice.canRetry },
                        progress = null,
                        resultVisible = true,
                        notice = result.notice,
                        httpStatus = result.httpStatus,
                        errorDetails = result.errorDetails,
                    )
                }
            }
    }
}

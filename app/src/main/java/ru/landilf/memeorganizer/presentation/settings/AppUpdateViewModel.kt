package ru.landilf.memeorganizer.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.data.update.AppRelease
import ru.landilf.memeorganizer.data.update.AppUpdateCheck
import ru.landilf.memeorganizer.data.update.AppUpdateIncompatibleException
import ru.landilf.memeorganizer.data.update.AppUpdateOfflineException
import ru.landilf.memeorganizer.data.update.GitHubAppUpdater
import ru.landilf.memeorganizer.data.update.GitHubHttpException
import ru.landilf.memeorganizer.domain.repository.AppSettingsRepository

enum class AppUpdateNotice {
    None,
    UpToDate,
    Offline,
    RateLimited,
    Incompatible,
    PermissionDenied,
    Error,
}

data class AppUpdateUiState(
    val checking: Boolean = false,
    val available: AppRelease? = null,
    val downloadProgress: Float? = null,
    val downloadedApk: File? = null,
    val failureVisible: Boolean = false,
    val notice: AppUpdateNotice = AppUpdateNotice.None,
)

@HiltViewModel
class AppUpdateViewModel
@Inject
constructor(
    private val updater: GitHubAppUpdater,
    private val settingsRepository: AppSettingsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(AppUpdateUiState())
    val state = _state.asStateFlow()
    private var downloadJob: Job? = null

    private var checkJob: Job? = null

    fun cancelCheck() {
        checkJob?.cancel()
        checkJob = null
        _state.update { it.copy(checking = false, notice = AppUpdateNotice.None) }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
    }

    init {
        viewModelScope.launch {
            if (settingsRepository.observeSettings().first().automaticUpdateChecksEnabled) {
                checkForUpdates(manual = false)
            }
        }
    }

    fun checkForUpdates(manual: Boolean = true) {
        if (_state.value.checking || _state.value.downloadProgress != null) return
        _state.update { it.copy(checking = true, notice = AppUpdateNotice.None) }
        checkJob =
            viewModelScope.launch {
                try {
                    val period = settingsRepository.observeSettings().first().updateCheckPeriod
                    when (val result = updater.check(manual, period.days * 24 * 60 * 60 * 1_000)) {
                        is AppUpdateCheck.Available ->
                            _state.update { it.copy(checking = false, available = result.release) }
                        AppUpdateCheck.UpToDate ->
                            _state.update {
                                it.copy(
                                    checking = false,
                                    notice =
                                        if (manual) AppUpdateNotice.UpToDate
                                        else AppUpdateNotice.None,
                                )
                            }
                        AppUpdateCheck.Offline ->
                            _state.update {
                                it.copy(
                                    checking = false,
                                    notice =
                                        if (manual) AppUpdateNotice.Offline
                                        else AppUpdateNotice.None,
                                )
                            }
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    AppLogger.mlError(error) { "app_update.check.failed" }
                    val notice =
                        if (error is GitHubHttpException && error.rateLimited) {
                            AppUpdateNotice.RateLimited
                        } else AppUpdateNotice.Error
                    _state.update {
                        it.copy(
                            checking = false,
                            notice = if (manual) notice else AppUpdateNotice.None,
                        )
                    }
                }
            }
    }

    fun postpone(release: AppRelease) {
        _state.update { it.copy(available = null) }
        viewModelScope.launch { updater.dismiss(release) }
    }

    fun download(release: AppRelease) {
        if (_state.value.downloadProgress != null) return
        _state.update {
            it.copy(
                available = null,
                downloadProgress = 0f,
                failureVisible = false,
                notice = AppUpdateNotice.None,
            )
        }
        downloadJob =
            viewModelScope.launch {
                try {
                    val apk =
                        updater.download(release) { bytes, total ->
                            _state.update {
                                it.copy(
                                    downloadProgress = (bytes.toFloat() / total).coerceIn(0f, 1f)
                                )
                            }
                        }
                    _state.update { it.copy(downloadProgress = null, downloadedApk = apk) }
                } catch (error: CancellationException) {
                    _state.update {
                        it.copy(
                            downloadProgress = null,
                            available = null,
                            notice = AppUpdateNotice.None,
                        )
                    }
                    throw error
                } catch (_: AppUpdateOfflineException) {
                    _state.update {
                        it.copy(
                            downloadProgress = null,
                            failureVisible = true,
                            notice = AppUpdateNotice.Offline,
                        )
                    }
                } catch (error: AppUpdateIncompatibleException) {
                    AppLogger.mlError(error) { "app_update.incompatible" }
                    _state.update {
                        it.copy(
                            downloadProgress = null,
                            failureVisible = true,
                            notice = AppUpdateNotice.Incompatible,
                        )
                    }
                } catch (error: Exception) {
                    AppLogger.mlError(error) { "app_update.download.failed" }
                    _state.update {
                        it.copy(
                            downloadProgress = null,
                            failureVisible = true,
                            notice = AppUpdateNotice.Error,
                        )
                    }
                }
            }
    }

    fun clearDownloadedApk(notice: AppUpdateNotice = AppUpdateNotice.None) {
        _state.update {
            it.copy(
                downloadedApk = null,
                failureVisible = notice != AppUpdateNotice.None,
                notice = notice,
            )
        }
    }

    fun dismissFailure() {
        _state.update { it.copy(failureVisible = false) }
    }
}

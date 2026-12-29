package ru.landilf.memeorganizer.presentation.settings

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.data.ml.GitHubModelUpdater
import ru.landilf.memeorganizer.data.ml.LocalModelInstaller
import ru.landilf.memeorganizer.data.ml.ModelDownloadProgress
import ru.landilf.memeorganizer.data.ml.ModelRelease
import ru.landilf.memeorganizer.data.ml.ModelUpdateOfflineException
import ru.landilf.memeorganizer.domain.repository.MediaIndexingRepository

data class DeveloperModelReleaseUiState(
    val visible: Boolean = false,
    val loading: Boolean = false,
    val checkingCompatibility: Boolean = false,
    val releases: List<ModelRelease> = emptyList(),
    val installedTag: String? = null,
    val selectedRelease: ModelRelease? = null,
    val retryRelease: ModelRelease? = null,
    val progress: ModelDownloadProgress? = null,
    val httpStatus: Int? = null,
    val errorDetails: String? = null,
    val notice: ModelUpdateNotice = ModelUpdateNotice.None,
)

internal class DeveloperModelActions(
    private val scope: CoroutineScope,
    private val modelInstaller: LocalModelInstaller,
    private val modelUpdater: GitHubModelUpdater,
    private val mediaIndexingRepository: MediaIndexingRepository,
    private val isBusy: () -> Boolean,
) {
    private var modelInstallJob: Job? = null
    private var modelSelectionJob: Job? = null

    fun cancelModelInstall() {
        modelInstallJob?.cancel()
    }

    private val _modelReleaseState = MutableStateFlow(DeveloperModelReleaseUiState())
    val modelReleaseState = _modelReleaseState.asStateFlow()

    fun openModelReleasePicker() {
        if (
            isBusy() ||
                _modelReleaseState.value.loading ||
                _modelReleaseState.value.progress != null
        )
            return
        _modelReleaseState.value = DeveloperModelReleaseUiState(visible = true, loading = true)
        modelSelectionJob =
            scope.launch {
                try {
                    val installedTag = modelInstaller.activePackage()?.releaseTag
                    val releases = modelUpdater.availableReleases()
                    _modelReleaseState.value =
                        DeveloperModelReleaseUiState(
                            visible = true,
                            releases = releases,
                            installedTag = installedTag,
                        )
                } catch (error: CancellationException) {
                    throw error
                } catch (_: ModelUpdateOfflineException) {
                    _modelReleaseState.value =
                        DeveloperModelReleaseUiState(
                            visible = true,
                            notice = ModelUpdateNotice.Offline,
                        )
                } catch (error: Exception) {
                    AppLogger.mlError(error) { "developer.model_releases.load.failed" }
                    _modelReleaseState.value =
                        DeveloperModelReleaseUiState(
                            visible = true,
                            notice = error.modelCheckNotice(),
                        )
                }
            }
    }

    fun selectModelRelease(release: ModelRelease) {
        if (_modelReleaseState.value.loading || _modelReleaseState.value.progress != null) return
        _modelReleaseState.update {
            it.copy(
                loading = true,
                checkingCompatibility = true,
                notice = ModelUpdateNotice.None,
                errorDetails = null,
            )
        }
        modelSelectionJob =
            scope.launch {
                try {
                    val checkedRelease = modelUpdater.checkReleaseCompatibility(release)
                    _modelReleaseState.update {
                        it.copy(
                            loading = false,
                            checkingCompatibility = false,
                            selectedRelease = checkedRelease,
                        )
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: ModelUpdateOfflineException) {
                    _modelReleaseState.update {
                        it.copy(
                            loading = false,
                            checkingCompatibility = false,
                            notice = ModelUpdateNotice.Offline,
                        )
                    }
                } catch (_: ru.landilf.memeorganizer.data.ml.IncompatibleModelException) {
                    _modelReleaseState.update {
                        it.copy(
                            loading = false,
                            checkingCompatibility = false,
                            notice = ModelUpdateNotice.Incompatible,
                        )
                    }
                } catch (_: ru.landilf.memeorganizer.data.ml.MissingModelCompatibilityException) {
                    _modelReleaseState.update {
                        it.copy(
                            loading = false,
                            checkingCompatibility = false,
                            notice = ModelUpdateNotice.CompatibilityUnknown,
                        )
                    }
                } catch (error: Exception) {
                    AppLogger.mlError(error) { "developer.model_releases.compatibility.failed" }
                    _modelReleaseState.update {
                        it.copy(
                            loading = false,
                            checkingCompatibility = false,
                            notice = error.modelCheckNotice(),
                        )
                    }
                }
            }
    }

    fun dismissModelReleaseSelection() {
        _modelReleaseState.update { it.copy(selectedRelease = null) }
    }

    fun dismissModelReleasePicker() {
        if (_modelReleaseState.value.progress != null) return
        modelSelectionJob?.cancel()
        _modelReleaseState.update {
            it.copy(
                visible = false,
                loading = false,
                checkingCompatibility = false,
                selectedRelease = null,
                retryRelease = null,
                releases = emptyList(),
                notice = ModelUpdateNotice.None,
                errorDetails = null,
            )
        }
    }

    fun installSelectedModelRelease() {
        val state = _modelReleaseState.value
        val release = state.selectedRelease ?: state.retryRelease ?: return
        if (_modelReleaseState.value.progress != null) return
        _modelReleaseState.update {
            it.copy(
                selectedRelease = null,
                retryRelease = null,
                progress = ModelDownloadProgress.Downloading(0, release.archiveSizeBytes),
                errorDetails = null,
                notice = ModelUpdateNotice.None,
            )
        }
        modelInstallJob =
            scope.launch {
                val result =
                    try {
                        modelUpdater.installModel(
                            release,
                            mediaIndexingRepository,
                            InstallSource.Developer,
                        ) { progress ->
                            _modelReleaseState.update { it.copy(progress = progress) }
                        }
                    } catch (error: CancellationException) {
                        _modelReleaseState.value = DeveloperModelReleaseUiState()
                        throw error
                    }
                _modelReleaseState.update {
                    if (result.notice == ModelUpdateNotice.Installed) {
                        DeveloperModelReleaseUiState(
                            installedTag = release.tag,
                            notice = result.notice,
                        )
                    } else {
                        it.copy(
                            visible = true,
                            progress = null,
                            retryRelease = release.takeIf { result.notice.canRetry },
                            notice = result.notice,
                            httpStatus = result.httpStatus,
                            errorDetails = result.errorDetails,
                        )
                    }
                }
            }
    }
}

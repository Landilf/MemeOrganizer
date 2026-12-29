package ru.landilf.memeorganizer.presentation.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.core.logging.DebugLogExporter
import ru.landilf.memeorganizer.core.logging.LogCleanupException
import ru.landilf.memeorganizer.data.indexing.IndexingNotifier
import ru.landilf.memeorganizer.data.ml.AsrSmokeTestResult
import ru.landilf.memeorganizer.data.ml.AsrSmokeTestRunner
import ru.landilf.memeorganizer.data.ml.FusionSmokeTestResult
import ru.landilf.memeorganizer.data.ml.FusionSmokeTestRunner
import ru.landilf.memeorganizer.data.ml.GitHubModelUpdater
import ru.landilf.memeorganizer.data.ml.LocalModelInstaller
import ru.landilf.memeorganizer.data.ml.ModelDownloadProgress
import ru.landilf.memeorganizer.data.ml.ModelRelease
import ru.landilf.memeorganizer.data.ml.ModelUpdateOfflineException
import ru.landilf.memeorganizer.data.ml.OcrSmokeTestResult
import ru.landilf.memeorganizer.data.ml.OcrSmokeTestRunner
import ru.landilf.memeorganizer.domain.model.settings.AppSettings
import ru.landilf.memeorganizer.domain.model.settings.DEFAULT_LOG_LOCATION
import ru.landilf.memeorganizer.domain.model.settings.DEFAULT_LOG_PATH
import ru.landilf.memeorganizer.domain.repository.AppSettingsRepository
import ru.landilf.memeorganizer.domain.repository.MediaIndexingRepository
import ru.landilf.memeorganizer.domain.repository.MemeSearchRepository
import ru.landilf.memeorganizer.domain.usecase.meme.ObserveMemesUseCase

enum class DebugExportStatus {
    Idle,
    SavingLogFolder,
    LogFolderError,
    Exporting,
    ExportSuccess,
    ExportError,
    ExportCleanupError,
    Reindexing,
    ReindexSuccess,
    ReindexModelUnavailable,
    ReindexError,
    TestingFusion,
    FusionTestSuccess,
    FusionTestUnavailable,
    FusionTestError,
    TestingOcr,
    OcrTestSuccess,
    OcrTestUnavailable,
    OcrTestError,
    TestingAsr,
    AsrTestSuccess,
    AsrTestUnavailable,
    AsrTestError,
    SimulatingIndexingFailure,
    SimulatedIndexingFailure,
    SimulatedIndexingFailureError,
}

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

@HiltViewModel
class DeveloperViewModel
@Inject
constructor(
    private val exporter: DebugLogExporter,
    private val searchRepository: MemeSearchRepository,
    private val modelInstaller: LocalModelInstaller,
    private val fusionSmokeTestRunner: FusionSmokeTestRunner,
    private val ocrSmokeTestRunner: OcrSmokeTestRunner,
    private val asrSmokeTestRunner: AsrSmokeTestRunner,
    private val modelUpdater: GitHubModelUpdater,
    private val indexingNotifier: IndexingNotifier,
    observeMemes: ObserveMemesUseCase,
    private val mediaIndexingRepository: MediaIndexingRepository,
    private val settingsRepository: AppSettingsRepository,
) : ViewModel() {
    private val _status = MutableStateFlow(DebugExportStatus.Idle)
    val status = _status.asStateFlow()
    private val _testErrorDetails = MutableStateFlow<String?>(null)
    val testErrorDetails = _testErrorDetails.asStateFlow()
    private var operationJob: Job? = null
    private val _cancelling = MutableStateFlow(false)
    val cancelling = _cancelling.asStateFlow()
    private var modelInstallJob: Job? = null
    private var modelSelectionJob: Job? = null

    private fun launchOperation(
        start: CoroutineStart = CoroutineStart.DEFAULT,
        block: suspend CoroutineScope.() -> Unit,
    ) {
        operationJob =
            viewModelScope.launch(start = start, block = block).also { job ->
                job.invokeOnCompletion { cause ->
                    if (cause is CancellationException) {
                        if (_status.value != DebugExportStatus.ExportCleanupError)
                            _status.value = DebugExportStatus.Idle
                        _cancelling.value = false
                    }
                }
            }
    }

    fun cancelOperation() {
        if (_status.value.isBusy() && !_cancelling.value) {
            _cancelling.value = true
            operationJob?.cancel()
        }
    }

    fun cancelModelInstall() {
        modelInstallJob?.cancel()
    }

    private val _reindexedCount = MutableStateFlow(0)
    val reindexedCount = _reindexedCount.asStateFlow()
    private val _modelReleaseState = MutableStateFlow(DeveloperModelReleaseUiState())
    val modelReleaseState = _modelReleaseState.asStateFlow()
    val settings =
        settingsRepository
            .observeSettings()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())
    val memes =
        observeMemes().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setIndexingParallelism(value: Int) {
        viewModelScope.launch { settingsRepository.setIndexingParallelism(value) }
    }

    fun setVideoOcrFpsQuarters(value: Int) {
        viewModelScope.launch { settingsRepository.setVideoOcrFpsQuarters(value) }
    }

    private val _exportedFile = MutableStateFlow("")
    val exportedFile = _exportedFile.asStateFlow()

    // A folder change alone must never start an export.
    fun chooseLogFolder(tree: Uri?, exportMedia: Boolean?) {
        if (_status.value.isBusy()) return
        _status.value = DebugExportStatus.SavingLogFolder
        launchOperation(start = CoroutineStart.UNDISPATCHED) {
            val directory = tree?.toString() ?: DEFAULT_LOG_LOCATION
            val name =
                try {
                    val label =
                        if (tree == null) DEFAULT_LOG_PATH else exporter.rememberLogTree(tree)
                    settingsRepository.setLogDirectory(directory, label)
                    label
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    AppLogger.app { "debug.folder.failed type=${error.javaClass.simpleName}" }
                    _status.value = DebugExportStatus.LogFolderError
                    return@launchOperation
                }
            if (exportMedia == null) _status.value = DebugExportStatus.Idle
            else writeLogs(directory, name, exportMedia)
        }
    }

    fun export(includeMedia: Boolean) {
        if (_status.value.isBusy()) return
        val current = settings.value
        val directory = current.logDirectoryUri ?: return
        launchOperation(start = CoroutineStart.UNDISPATCHED) {
            writeLogs(directory, current.logDirectoryName.orEmpty(), includeMedia)
        }
    }

    private suspend fun writeLogs(directory: String, name: String, includeMedia: Boolean) {
        _status.value = DebugExportStatus.Exporting
        try {
            val file = exporter.export(directory, includeMedia)
            _exportedFile.value = "$name/$file"
            _status.value = DebugExportStatus.ExportSuccess
        } catch (error: CancellationException) {
            throw error
        } catch (error: LogCleanupException) {
            _status.value = DebugExportStatus.ExportCleanupError
        } catch (error: Exception) {
            AppLogger.app { "debug.export.failed type=${error.javaClass.simpleName}" }
            _status.value = DebugExportStatus.ExportError
        }
    }

    fun clearStatus() {
        _status.update { DebugExportStatus.Idle }
        _testErrorDetails.value = null
    }

    fun requestReindexAll() {
        reindexAll()
    }

    private fun reindexAll() {
        if (_status.value.isBusy()) return
        _status.value = DebugExportStatus.Reindexing
        launchOperation {
            try {
                val result = searchRepository.reindexAll()
                _reindexedCount.value = result.indexedCount
                _status.value =
                    if (result.modelAvailable) {
                        indexingNotifier.completed()
                        DebugExportStatus.ReindexSuccess
                    } else {
                        DebugExportStatus.ReindexModelUnavailable
                    }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AppLogger.app { "debug.reindex.failed type=${error.javaClass.simpleName}" }
                indexingNotifier.failed()
                _status.value = DebugExportStatus.ReindexError
            }
        }
    }

    fun runFusionSmokeTest() {
        if (_status.value.isBusy()) return
        _testErrorDetails.value = null
        _status.value = DebugExportStatus.TestingFusion
        launchOperation {
            try {
                modelInstaller.withModelFiles {
                    val modelPackage = modelInstaller.activePackage()
                    if (modelPackage == null) {
                        _status.value = DebugExportStatus.FusionTestUnavailable
                        return@withModelFiles
                    }
                    _status.value =
                        when (val result = fusionSmokeTestRunner.run(modelPackage)) {
                            is FusionSmokeTestResult.Passed -> {
                                AppLogger.ml {
                                    "fusion.smoke_test.passed count=${result.testCount}"
                                }
                                DebugExportStatus.FusionTestSuccess
                            }

                            FusionSmokeTestResult.Unavailable ->
                                DebugExportStatus.FusionTestUnavailable
                        }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AppLogger.mlError(error) { "fusion.smoke_test.failed" }
                _testErrorDetails.value = android.util.Log.getStackTraceString(error)
                _status.value = DebugExportStatus.FusionTestError
            }
        }
    }

    fun runOcrSmokeTest() {
        if (_status.value.isBusy()) return
        _testErrorDetails.value = null
        _status.value = DebugExportStatus.TestingOcr
        launchOperation {
            try {
                modelInstaller.withModelFiles {
                    val modelPackage = modelInstaller.activePackage()
                    _status.value =
                        when {
                            modelPackage == null -> DebugExportStatus.OcrTestUnavailable
                            ocrSmokeTestRunner.run(modelPackage) is OcrSmokeTestResult.Passed ->
                                DebugExportStatus.OcrTestSuccess
                            else -> DebugExportStatus.OcrTestUnavailable
                        }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AppLogger.mlError(error) { "ocr.smoke_test.failed" }
                _testErrorDetails.value = android.util.Log.getStackTraceString(error)
                _status.value = DebugExportStatus.OcrTestError
            }
        }
    }

    fun runAsrSmokeTest() {
        if (_status.value.isBusy()) return
        _testErrorDetails.value = null
        _status.value = DebugExportStatus.TestingAsr
        launchOperation {
            try {
                modelInstaller.withModelFiles {
                    val modelPackage = modelInstaller.activePackage()
                    _status.value =
                        when {
                            modelPackage == null -> DebugExportStatus.AsrTestUnavailable
                            asrSmokeTestRunner.run(modelPackage) is AsrSmokeTestResult.Passed -> {
                                DebugExportStatus.AsrTestSuccess
                            }

                            else -> DebugExportStatus.AsrTestUnavailable
                        }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AppLogger.mlError(error) { "asr.smoke_test.failed" }
                _testErrorDetails.value = android.util.Log.getStackTraceString(error)
                _status.value = DebugExportStatus.AsrTestError
            }
        }
    }

    fun openModelReleasePicker() {
        if (
            _status.value.isBusy() ||
                _modelReleaseState.value.loading ||
                _modelReleaseState.value.progress != null
        )
            return
        _modelReleaseState.value = DeveloperModelReleaseUiState(visible = true, loading = true)
        modelSelectionJob =
            viewModelScope.launch {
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
            viewModelScope.launch {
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
            viewModelScope.launch {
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

    fun simulateIndexingFailure(memeId: Long) {
        if (_status.value.isBusy()) return
        _status.value = DebugExportStatus.SimulatingIndexingFailure
        launchOperation {
            try {
                mediaIndexingRepository.simulateFailureForDebug(memeId)
                _status.value = DebugExportStatus.SimulatedIndexingFailure
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AppLogger.app {
                    "debug.indexing_failure_simulation.failed type=${error.javaClass.simpleName}"
                }
                _status.value = DebugExportStatus.SimulatedIndexingFailureError
            }
        }
    }
}

internal fun DebugExportStatus.isBusy(): Boolean =
    this in
        setOf(
            DebugExportStatus.SavingLogFolder,
            DebugExportStatus.Exporting,
            DebugExportStatus.Reindexing,
            DebugExportStatus.TestingFusion,
            DebugExportStatus.TestingOcr,
            DebugExportStatus.TestingAsr,
            DebugExportStatus.SimulatingIndexingFailure,
        )

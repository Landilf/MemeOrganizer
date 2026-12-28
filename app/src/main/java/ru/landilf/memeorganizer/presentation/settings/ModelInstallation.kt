package ru.landilf.memeorganizer.presentation.settings

import androidx.annotation.StringRes
import kotlinx.coroutines.CancellationException
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.data.ml.GitHubModelUpdater
import ru.landilf.memeorganizer.data.ml.IncompatibleModelException
import ru.landilf.memeorganizer.data.ml.InsufficientModelStorageException
import ru.landilf.memeorganizer.data.ml.ModelDownloadNetworkException
import ru.landilf.memeorganizer.data.ml.ModelDownloadProgress
import ru.landilf.memeorganizer.data.ml.ModelRelease
import ru.landilf.memeorganizer.data.ml.ModelUpdateOfflineException
import ru.landilf.memeorganizer.data.update.GitHubHttpException
import ru.landilf.memeorganizer.domain.repository.MediaIndexingRepository

enum class ModelUpdateNotice(@StringRes val message: Int? = null, val canRetry: Boolean = false) {
    None,
    UpToDate(R.string.settings_model_update_up_to_date),
    Offline(R.string.settings_model_update_offline, canRetry = true),
    RateLimited(R.string.settings_update_rate_limited),
    Installed(R.string.settings_model_update_installed),
    InsufficientStorage(R.string.settings_model_storage_error),
    Incompatible(R.string.settings_model_incompatible),
    CompatibilityUnknown(R.string.developer_model_release_compatibility_unknown),
    NetworkError(R.string.model_download_network_error, canRetry = true),
    HttpError(R.string.settings_model_update_error, canRetry = true),
    Error(R.string.settings_model_update_error),
}

internal fun Exception.modelCheckNotice(): ModelUpdateNotice =
    if (this is GitHubHttpException && rateLimited) ModelUpdateNotice.RateLimited
    else ModelUpdateNotice.Error

internal data class ModelInstallResult(
    val notice: ModelUpdateNotice,
    val httpStatus: Int? = null,
    val errorDetails: String? = null,
)

internal fun Exception.installFailure(): ModelInstallResult {
    val notice =
        when (this) {
            is CancellationException -> throw this
            is ModelUpdateOfflineException -> ModelUpdateNotice.Offline
            is InsufficientModelStorageException -> ModelUpdateNotice.InsufficientStorage
            is IncompatibleModelException -> ModelUpdateNotice.Incompatible
            is ModelDownloadNetworkException -> ModelUpdateNotice.NetworkError
            is GitHubHttpException ->
                if (rateLimited) ModelUpdateNotice.RateLimited else ModelUpdateNotice.HttpError
            else -> ModelUpdateNotice.Error
        }
    return ModelInstallResult(
        notice = notice,
        httpStatus = (this as? GitHubHttpException)?.statusCode,
        errorDetails = stackTraceToString(),
    )
}

internal enum class InstallSource(val logPrefix: String, val resumeFailure: String) {
    Update("update.install", "media_indexing.resume.failed"),
    Developer(
        "developer.model_releases.install",
        "developer.model_releases.install.resume_indexing.failed",
    ),
}

internal suspend fun GitHubModelUpdater.installModel(
    release: ModelRelease,
    indexing: MediaIndexingRepository,
    source: InstallSource,
    onProgress: (ModelDownloadProgress) -> Unit,
): ModelInstallResult {
    try {
        downloadAndInstall(release, onProgress)
    } catch (error: Exception) {
        val failure = error.installFailure()
        val event =
            when (failure.notice) {
                ModelUpdateNotice.Offline -> null
                ModelUpdateNotice.InsufficientStorage -> "storage_insufficient"
                ModelUpdateNotice.Incompatible -> "incompatible"
                else -> "failed"
            }
        if (event != null) AppLogger.mlError(error) { "${source.logPrefix}.$event" }
        return failure
    }

    // The package is already active even if rescheduling pending work fails.
    try {
        indexing.resumePending()
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        AppLogger.mlError(error) { source.resumeFailure }
    }
    return ModelInstallResult(ModelUpdateNotice.Installed)
}

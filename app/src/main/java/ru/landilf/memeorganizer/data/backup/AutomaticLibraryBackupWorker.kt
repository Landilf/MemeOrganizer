package ru.landilf.memeorganizer.data.backup

import android.content.Context
import androidx.core.net.toUri
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.domain.repository.AppSettingsRepository
import ru.landilf.memeorganizer.domain.repository.LibraryBackupRepository

class AutomaticLibraryBackupWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val dependencies =
            EntryPointAccessors.fromApplication(
                applicationContext,
                AutomaticBackupWorkerEntryPoint::class.java,
            )
        val settingsRepository = dependencies.settingsRepository()
        val settings = settingsRepository.observeSettings().first()
        if (!settings.automaticBackupEnabled || settings.automaticBackupDirectoryUri == null) {
            return Result.success(workDataOf(SKIPPED to true))
        }
        return try {
            val summary =
                dependencies
                    .backupRepository()
                    .createInDirectory(settings.automaticBackupDirectoryUri.toUri())
            settingsRepository.recordAutomaticBackupSuccess(System.currentTimeMillis())
            AppLogger.app { "backup.automatic.success" }
            Result.success(
                workDataOf(MEME_COUNT to summary.memeCount, ALBUM_COUNT to summary.albumCount)
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            val message = error.message?.take(MAX_ERROR_LENGTH) ?: error.javaClass.simpleName
            settingsRepository.recordAutomaticBackupError(message)
            AppLogger.app { "backup.automatic.failed type=${error.javaClass.simpleName}" }
            Result.failure()
        }
    }

    internal companion object {
        const val MEME_COUNT = "meme_count"
        const val ALBUM_COUNT = "album_count"
        const val SKIPPED = "skipped"
        private const val MAX_ERROR_LENGTH = 240
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface AutomaticBackupWorkerEntryPoint {
    fun settingsRepository(): AppSettingsRepository

    fun backupRepository(): LibraryBackupRepository
}

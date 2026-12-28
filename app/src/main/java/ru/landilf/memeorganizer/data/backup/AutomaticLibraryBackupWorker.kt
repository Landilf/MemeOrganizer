package ru.landilf.memeorganizer.data.backup

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.domain.model.settings.BackupMode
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
        dependencies.imports().awaitIdle()
        val settings = settingsRepository.observeSettings().first()
        val changes = inputData.getBoolean(CHANGES, false)
        val manual = inputData.getBoolean(MANUAL, false)
        val expected = if (changes) BackupMode.Changes else BackupMode.Scheduled
        val directory = settings.automaticBackupDirectoryUri
        if ((!manual && settings.backupMode != expected) || directory == null) {
            return Result.success(workDataOf(SKIPPED to true))
        }
        return try {
            var lastUpdate = 0L
            val showBytes: (Long, Long) -> Unit = { written, total ->
                val now = android.os.SystemClock.elapsedRealtime()
                if (total >= 128L * 1024 * 1024 && now - lastUpdate >= 1000) {
                    lastUpdate = now
                    runCatching {
                        val manager =
                            applicationContext.getSystemService(NotificationManager::class.java)
                        if (
                            manager.areNotificationsEnabled() &&
                                (Build.VERSION.SDK_INT < 33 ||
                                    applicationContext.checkSelfPermission(
                                        android.Manifest.permission.POST_NOTIFICATIONS
                                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED)
                        ) {
                            val percent = (written.toDouble() / total * 100).toInt().coerceIn(0, 99)
                            manager.notify(
                                id.hashCode(),
                                notification(R.string.settings_library_backup_creating)
                                    .setOngoing(true)
                                    .setProgress(100, percent, false)
                                    .build(),
                            )
                        }
                    }
                }
            }
            val summary =
                dependencies.backupRepository().saveArchive(
                    directory.toUri(),
                    !manual,
                    settings.backupCopies,
                    onBytes = showBytes,
                ) { bytes ->
                    if (bytes >= 128L * 1024 * 1024) {
                        val status =
                            notification(R.string.settings_library_backup_creating)
                                .setOngoing(true)
                                .setProgress(0, 0, true)
                                .build()
                        val type =
                            if (Build.VERSION.SDK_INT >= 29)
                                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                            else 0
                        setForeground(ForegroundInfo(id.hashCode(), status, type))
                    }
                } ?: return Result.success(workDataOf(SKIPPED to true))
            settingsRepository.recordAutomaticBackupSuccess(directory, System.currentTimeMillis())
            AppLogger.app { "backup.automatic.success" }
            Result.success(
                workDataOf(MEME_COUNT to summary.memeCount, ALBUM_COUNT to summary.albumCount)
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (shouldRetryBackup(error, manual, runAttemptCount)) {
                AppLogger.app {
                    "backup.automatic.retry attempt=$runAttemptCount type=${error.javaClass.simpleName}"
                }
                return Result.retry()
            }
            val message = error.message?.take(MAX_ERROR_LENGTH) ?: error.javaClass.simpleName
            settingsRepository.recordAutomaticBackupError(directory, message)
            AppLogger.app { "backup.automatic.failed type=${error.javaClass.simpleName}" }
            if (!manual)
                runCatching {
                    val manager =
                        applicationContext.getSystemService(NotificationManager::class.java)
                    if (
                        manager.areNotificationsEnabled() &&
                            (Build.VERSION.SDK_INT < 33 ||
                                applicationContext.checkSelfPermission(
                                    android.Manifest.permission.POST_NOTIFICATIONS
                                ) == android.content.pm.PackageManager.PERMISSION_GRANTED)
                    ) {
                        manager.notify(7402, notification(R.string.backup_failed_notice).build())
                    }
                }
            Result.failure()
        }
    }

    private fun notification(message: Int): NotificationCompat.Builder {
        val title = applicationContext.getString(R.string.settings_automatic_backup)
        applicationContext
            .getSystemService(NotificationManager::class.java)
            .createNotificationChannel(
                NotificationChannel("library_backup", title, NotificationManager.IMPORTANCE_LOW)
            )
        return NotificationCompat.Builder(applicationContext, "library_backup")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(applicationContext.getString(message))
            .setOnlyAlertOnce(true)
    }

    internal companion object {
        const val CHANGES = "after_changes"
        const val MANUAL = "manual"
        const val MEME_COUNT = "meme_count"
        const val ALBUM_COUNT = "album_count"
        const val SKIPPED = "skipped"
        private const val MAX_ERROR_LENGTH = 240
    }
}

internal fun shouldRetryBackup(error: Exception, manual: Boolean, attempts: Int): Boolean =
    !manual && attempts < 3 && error is IOException && error !is java.util.zip.ZipException

@EntryPoint
@InstallIn(SingletonComponent::class)
interface AutomaticBackupWorkerEntryPoint {
    fun imports(): ru.landilf.memeorganizer.domain.usecase.meme.ImportMemesUseCase

    fun settingsRepository(): AppSettingsRepository

    fun backupRepository(): LibraryBackupRepository
}

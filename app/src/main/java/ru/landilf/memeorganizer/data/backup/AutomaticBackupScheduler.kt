package ru.landilf.memeorganizer.data.backup

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.await
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.domain.model.backup.LibraryBackupSummary
import ru.landilf.memeorganizer.domain.model.settings.AppSettings
import ru.landilf.memeorganizer.domain.model.settings.AutomaticBackupPeriod
import ru.landilf.memeorganizer.domain.model.settings.BackupMode
import ru.landilf.memeorganizer.domain.repository.AppSettingsRepository
import ru.landilf.memeorganizer.domain.repository.ChangeBackupScheduler

@Singleton
class AutomaticBackupScheduler
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val settings: AppSettingsRepository,
) : ChangeBackupScheduler {
    private val changeLock = Mutex()

    fun schedule(period: AutomaticBackupPeriod) {
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<AutomaticLibraryBackupWorker>(period.days, TimeUnit.DAYS)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                    .build(),
            )
    }

    fun scheduleIntegrityCheck() {
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(
                "library_backup_integrity",
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<AutomaticLibraryBackupWorker>(7, TimeUnit.DAYS)
                    .setInputData(workDataOf(AutomaticLibraryBackupWorker.CHANGES to true))
                    .setInitialDelay(7, TimeUnit.DAYS)
                    .addTag("library_backup_integrity")
                    .build(),
            )
    }

    fun cancelPeriodic() {
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_WORK_NAME)
    }

    fun cancelChanges() {
        val manager = WorkManager.getInstance(context)
        manager.cancelUniqueWork("library_backup_integrity")
        manager.cancelUniqueWork(CHANGE_WORK_NAME)
        manager.cancelAllWorkByTag(CHANGE_WORK_NAME)
    }

    override suspend fun afterChanges() {
        // Room and concurrent imports can otherwise append multiple follow-ups to a running job.
        changeLock.withLock {
            scheduleChangeBackup(
                settings = { settings.observeSettings().first() },
                enqueue = ::enqueueChanges,
                reportError = settings::recordAutomaticBackupError,
            )
        }
    }

    private suspend fun enqueueChanges() {
        val manager = WorkManager.getInstance(context)
        val jobs = manager.getWorkInfosByTagFlow(CHANGE_WORK_NAME).first()
        if (!needsChangeRequest(jobs)) return
        // Independent requests survive a failed in-flight write. changeLock serializes admission.
        manager
            .enqueue(
                OneTimeWorkRequestBuilder<AutomaticLibraryBackupWorker>()
                    .addTag(CHANGE_WORK_NAME)
                    .setInputData(workDataOf(AutomaticLibraryBackupWorker.CHANGES to true))
                    .setInitialDelay(15, TimeUnit.MINUTES)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                    .build()
            )
            .await()
    }

    internal fun automaticStatus(mode: BackupMode): Flow<AutomaticBackupStatus?> = flow {
        val manager = WorkManager.getInstance(context)
        val jobs =
            when (mode) {
                BackupMode.Manual -> {
                    emit(null)
                    return@flow
                }
                BackupMode.Changes -> manager.getWorkInfosByTagFlow(CHANGE_WORK_NAME)
                BackupMode.Scheduled -> manager.getWorkInfosForUniqueWorkFlow(PERIODIC_WORK_NAME)
            }
        emitAll(jobs.map { automaticBackupStatus(it, mode) })
    }

    internal fun runNow(): Flow<ImmediateBackupStatus> = flow {
        val manager = WorkManager.getInstance(context)
        manager
            .enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<AutomaticLibraryBackupWorker>()
                    .setInputData(workDataOf(AutomaticLibraryBackupWorker.MANUAL to true))
                    .build(),
            )
            .await()
        // KEEP can retain a running request with a different ID. Read it only after enqueue.
        emitAll(manager.getWorkInfosForUniqueWorkFlow(IMMEDIATE_WORK_NAME).backupStatuses())
    }

    private companion object {
        const val CHANGE_WORK_NAME = "automatic_library_backup_changes"
        const val PERIODIC_WORK_NAME = "automatic_library_backup_periodic"
        const val IMMEDIATE_WORK_NAME = "automatic_library_backup_immediate"
    }
}

internal enum class AutomaticBackupStatus {
    Waiting,
    Scheduled,
    Running,
    Retrying,
}

internal fun needsChangeRequest(jobs: List<WorkInfo>): Boolean = jobs.none {
    it.state == WorkInfo.State.ENQUEUED
}

internal fun automaticBackupStatus(jobs: List<WorkInfo>, mode: BackupMode): AutomaticBackupStatus? {
    val waiting = jobs.filter { it.state == WorkInfo.State.ENQUEUED }
    return when {
        mode == BackupMode.Manual -> null
        jobs.any { it.state == WorkInfo.State.RUNNING } -> AutomaticBackupStatus.Running
        waiting.any { it.runAttemptCount > 0 } -> AutomaticBackupStatus.Retrying
        waiting.isEmpty() -> null
        mode == BackupMode.Scheduled -> AutomaticBackupStatus.Scheduled
        else -> AutomaticBackupStatus.Waiting
    }
}

internal suspend fun scheduleChangeBackup(
    settings: suspend () -> AppSettings,
    enqueue: suspend () -> Unit,
    reportError: suspend (String, String) -> Unit,
) {
    var directory: String? = null
    try {
        val current = settings()
        directory = current.automaticBackupDirectoryUri
        if (current.backupMode == BackupMode.Changes && directory != null) {
            enqueue()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        try {
            if (directory != null) reportError(directory, e.javaClass.simpleName)
            else AppLogger.app { "backup.settings.failed type=${e.javaClass.simpleName}" }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            AppLogger.app {
                "backup.schedule.failed type=${e.javaClass.simpleName} report=${failure.javaClass.simpleName}"
            }
        }
    }
}

internal sealed interface ImmediateBackupStatus {
    data object Queued : ImmediateBackupStatus

    data object Running : ImmediateBackupStatus

    data class Created(val summary: LibraryBackupSummary) : ImmediateBackupStatus

    data object Failed : ImmediateBackupStatus

    data object Cancelled : ImmediateBackupStatus

    data object Skipped : ImmediateBackupStatus

    data object Unconfirmed : ImmediateBackupStatus

    val busy: Boolean
        get() = this == Queued || this == Running
}

internal fun Flow<List<WorkInfo>>.backupStatuses(): Flow<ImmediateBackupStatus> = flow {
    var observedId: UUID? = null
    emitAll(
        this@backupStatuses.transformWhile { jobs ->
            val job = jobs.singleOrNull()
            val status =
                if (job == null || (observedId != null && observedId != job.id)) {
                    ImmediateBackupStatus.Unconfirmed
                } else {
                    observedId = job.id
                    job.backupStatus()
                }
            emit(status)
            status.busy
        }
    )
}

private fun WorkInfo.backupStatus(): ImmediateBackupStatus =
    when (state) {
        WorkInfo.State.BLOCKED,
        WorkInfo.State.ENQUEUED -> ImmediateBackupStatus.Queued
        WorkInfo.State.RUNNING -> ImmediateBackupStatus.Running
        WorkInfo.State.CANCELLED -> ImmediateBackupStatus.Cancelled
        WorkInfo.State.FAILED -> ImmediateBackupStatus.Failed
        WorkInfo.State.SUCCEEDED -> {
            val memes = outputData.getInt(AutomaticLibraryBackupWorker.MEME_COUNT, -1)
            val albums = outputData.getInt(AutomaticLibraryBackupWorker.ALBUM_COUNT, -1)
            when {
                outputData.getBoolean(AutomaticLibraryBackupWorker.SKIPPED, false) ->
                    ImmediateBackupStatus.Skipped
                memes < 0 || albums < 0 -> ImmediateBackupStatus.Unconfirmed
                else -> ImmediateBackupStatus.Created(LibraryBackupSummary(memes, albums))
            }
        }
    }

package ru.landilf.memeorganizer.data.backup

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.await
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.transformWhile
import ru.landilf.memeorganizer.domain.model.backup.LibraryBackupSummary
import ru.landilf.memeorganizer.domain.model.settings.AutomaticBackupPeriod

@Singleton
class AutomaticBackupScheduler
@Inject
constructor(@param:ApplicationContext private val context: Context) {
    fun schedule(period: AutomaticBackupPeriod) {
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<AutomaticLibraryBackupWorker>(period.days, TimeUnit.DAYS)
                    .build(),
            )
    }

    fun cancel() {
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_WORK_NAME)
        WorkManager.getInstance(context).cancelUniqueWork(IMMEDIATE_WORK_NAME)
    }

    internal fun runNow(): Flow<ImmediateBackupStatus> = flow {
        val manager = WorkManager.getInstance(context)
        manager
            .enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<AutomaticLibraryBackupWorker>().build(),
            )
            .await()
        // KEEP can retain a running request with a different ID. Read it only after enqueue.
        emitAll(manager.getWorkInfosForUniqueWorkFlow(IMMEDIATE_WORK_NAME).backupStatuses())
    }

    private companion object {
        const val PERIODIC_WORK_NAME = "automatic_library_backup_periodic"
        const val IMMEDIATE_WORK_NAME = "automatic_library_backup_immediate"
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
        WorkInfo.State.BLOCKED, WorkInfo.State.ENQUEUED -> ImmediateBackupStatus.Queued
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

package ru.landilf.memeorganizer.data.backup

import androidx.work.Data
import androidx.work.WorkInfo
import androidx.work.workDataOf
import java.util.UUID
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import ru.landilf.memeorganizer.domain.model.backup.LibraryBackupSummary

class ImmediateBackupStatusTest {
    private val id = UUID.randomUUID()

    private fun job(state: WorkInfo.State, output: Data = Data.EMPTY, jobId: UUID = id) =
        listOf(WorkInfo(jobId, state, emptySet(), output))

    private fun counts(memes: Int, albums: Int) =
        workDataOf(
            AutomaticLibraryBackupWorker.MEME_COUNT to memes,
            AutomaticLibraryBackupWorker.ALBUM_COUNT to albums,
        )

    @Test
    fun followsTheActiveRequestAndStopsAtItsResult() = runTest {
        val statuses =
            flowOf(
                    job(WorkInfo.State.ENQUEUED),
                    job(WorkInfo.State.RUNNING),
                    job(WorkInfo.State.SUCCEEDED, counts(8, 2)),
                    job(WorkInfo.State.RUNNING, jobId = UUID.randomUUID()),
                )
                .backupStatuses()
                .toList()
        assertEquals(
            listOf(
                ImmediateBackupStatus.Queued,
                ImmediateBackupStatus.Running,
                ImmediateBackupStatus.Created(LibraryBackupSummary(8, 2)),
            ),
            statuses,
        )
    }

    @Test
    fun completedEmptyArchiveIsDifferentFromSkippedOrMissingOutput() = runTest {
        val skipped = workDataOf(AutomaticLibraryBackupWorker.SKIPPED to true)
        for ((output, expected) in
            listOf(
                counts(0, 0) to ImmediateBackupStatus.Created(LibraryBackupSummary(0, 0)),
                skipped to ImmediateBackupStatus.Skipped,
                Data.EMPTY to ImmediateBackupStatus.Unconfirmed,
                counts(5, -1) to ImmediateBackupStatus.Unconfirmed,
            )) {
            val result = flowOf(job(WorkInfo.State.SUCCEEDED, output)).backupStatuses().toList()
            assertEquals(listOf(expected), result)
        }
    }

    @Test
    fun neverReportsAnotherRequestsSuccess() = runTest {
        val replacement = job(WorkInfo.State.SUCCEEDED, counts(1, 1), UUID.randomUUID())
        val result = flowOf(job(WorkInfo.State.RUNNING), replacement).backupStatuses().toList()
        assertEquals(
            listOf(ImmediateBackupStatus.Running, ImmediateBackupStatus.Unconfirmed),
            result,
        )
    }

    @Test
    fun reportsFailureCancellationAndMissingWorkSeparately() = runTest {
        for ((jobs, expected) in
            listOf(
                job(WorkInfo.State.FAILED) to ImmediateBackupStatus.Failed,
                job(WorkInfo.State.CANCELLED) to ImmediateBackupStatus.Cancelled,
                emptyList<WorkInfo>() to ImmediateBackupStatus.Unconfirmed,
            )) {
            assertEquals(listOf(expected), flowOf(jobs).backupStatuses().toList())
        }
    }
}

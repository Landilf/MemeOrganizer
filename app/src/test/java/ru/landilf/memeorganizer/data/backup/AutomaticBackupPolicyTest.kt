package ru.landilf.memeorganizer.data.backup

import androidx.work.WorkInfo
import java.io.IOException
import java.util.UUID
import java.util.zip.ZipException
import org.junit.Assert.*
import org.junit.Test
import ru.landilf.memeorganizer.domain.model.settings.BackupMode

class AutomaticBackupPolicyTest {
    private fun job(state: WorkInfo.State, attempts: Int = 0) =
        WorkInfo(UUID.randomUUID(), state, emptySet(), runAttemptCount = attempts)

    @Test
    fun onlyAutomaticIoFailuresGetThreeRetries() {
        for (attempt in 0..3) {
            assertEquals(attempt < 3, shouldRetryBackup(IOException(), false, attempt))
        }
        assertFalse(shouldRetryBackup(IOException(), true, 0))
        assertFalse(shouldRetryBackup(ZipException(), false, 0))
        assertFalse(shouldRetryBackup(SecurityException(), false, 0))
        assertFalse(shouldRetryBackup(IllegalStateException(), false, 0))
    }

    @Test
    fun pendingRequestCoversNewChangesButRunningOrFailedRequestDoesNot() {
        val running = job(WorkInfo.State.RUNNING)
        val failed = job(WorkInfo.State.FAILED)
        assertTrue(needsChangeRequest(emptyList()))
        assertTrue(needsChangeRequest(listOf(running, failed)))
        assertTrue(needsChangeRequest(listOf(failed)))
        assertFalse(needsChangeRequest(listOf(running, job(WorkInfo.State.ENQUEUED))))
        assertFalse(needsChangeRequest(listOf(job(WorkInfo.State.ENQUEUED, 1))))
    }

    @Test
    fun runningTakesPriorityAndFinishedWorkIsHidden() {
        val waiting = job(WorkInfo.State.ENQUEUED)
        val retry = job(WorkInfo.State.ENQUEUED, 2)
        val running = job(WorkInfo.State.RUNNING)
        fun status(vararg jobs: WorkInfo) = automaticBackupStatus(jobs.toList(), BackupMode.Changes)
        assertEquals(AutomaticBackupStatus.Running, status(retry, running))
        assertEquals(AutomaticBackupStatus.Retrying, status(retry, waiting))
        assertEquals(AutomaticBackupStatus.Waiting, status(waiting))
        assertEquals(
            AutomaticBackupStatus.Scheduled,
            automaticBackupStatus(listOf(waiting), BackupMode.Scheduled),
        )
        assertNull(automaticBackupStatus(listOf(running), BackupMode.Manual))
        assertNull(status(job(WorkInfo.State.SUCCEEDED), job(WorkInfo.State.CANCELLED)))
    }
}

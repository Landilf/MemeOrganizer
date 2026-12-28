package ru.landilf.memeorganizer.data.backup

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import ru.landilf.memeorganizer.domain.model.settings.AppSettings
import ru.landilf.memeorganizer.domain.model.settings.BackupMode
import ru.landilf.memeorganizer.domain.model.settings.DEFAULT_BACKUP_LOCATION

class ChangeBackupTest {
    private val enabled =
        AppSettings(
            backupMode = BackupMode.Changes,
            automaticBackupDirectoryUri = DEFAULT_BACKUP_LOCATION,
        )

    @Test
    fun onlyConfiguredChangeModeEnqueues() = runTest {
        val requests = mutableListOf<AppSettings>()
        for (settings in
            listOf(
                enabled.copy(backupMode = BackupMode.Manual),
                enabled.copy(backupMode = BackupMode.Scheduled),
                enabled.copy(automaticBackupDirectoryUri = null),
                enabled,
            )) {
            scheduleChangeBackup(
                { settings },
                { requests += settings },
                { _, error -> fail(error) },
            )
        }
        assertEquals(listOf(enabled), requests)
    }

    @Test
    fun schedulingFailureIsRecordedWithoutFailingImport() = runTest {
        val errors = mutableListOf<String>()
        scheduleChangeBackup(
            { enabled },
            { error("enqueue") },
            { folder, error ->
                assertEquals(DEFAULT_BACKUP_LOCATION, folder)
                errors += error
            },
        )
        assertEquals(listOf("IllegalStateException"), errors)
    }

    @Test
    fun cancellationIsPropagatedWithoutRecordingAnError() = runTest {
        try {
            scheduleChangeBackup(
                { enabled },
                { throw CancellationException("stop") },
                { _, error -> fail(error) },
            )
            fail("Expected cancellation")
        } catch (e: CancellationException) {
            assertEquals("stop", e.message)
        }
    }
}

package ru.landilf.memeorganizer.data.settings

import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackupResultTest {
    @Test
    fun onlyCurrentFolderCanUpdateHistory() {
        val prefs = mutablePreferencesOf(AUTOMATIC_BACKUP_DIRECTORY_URI to "current")
        prefs.recordBackupResult("current", 10L, null)
        prefs.recordBackupResult("current", null, "failed")
        prefs.recordBackupResult("previous", 20L, null)
        prefs.recordBackupResult("previous", null, "old error")
        assertEquals(10L, prefs[AUTOMATIC_BACKUP_LAST_SUCCESS])
        assertEquals("failed", prefs[AUTOMATIC_BACKUP_LAST_ERROR])
        prefs.recordBackupResult("current", 30L, null)
        assertEquals(30L, prefs[AUTOMATIC_BACKUP_LAST_SUCCESS])
        assertNull(prefs[AUTOMATIC_BACKUP_LAST_ERROR])
    }
}

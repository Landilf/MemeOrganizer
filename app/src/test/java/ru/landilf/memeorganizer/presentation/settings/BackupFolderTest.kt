package ru.landilf.memeorganizer.presentation.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class BackupFolderTest {
    @Test
    fun firstSetupUsesOwnDirectory() {
        assertEquals("MemeOrganizer", nextBackupFolder(emptySet()))
    }

    @Test
    fun reinstallLeavesPriorFoldersAlone() {
        assertEquals(
            "MemeOrganizer (3)",
            nextBackupFolder(setOf("MEMEORGANIZER", "MemeOrganizer (2)")),
        )
    }
}

package ru.landilf.memeorganizer.domain.repository

import android.net.Uri
import ru.landilf.memeorganizer.domain.model.backup.LibraryBackupSummary
import ru.landilf.memeorganizer.domain.model.backup.LibraryRestoreSummary
import ru.landilf.memeorganizer.domain.model.backup.RestorePreview

interface LibraryBackupRepository {
    suspend fun prepareManualBackupFolder()

    suspend fun preview(source: Uri): RestorePreview

    suspend fun safetyCopy(): Uri?

    suspend fun create(destination: Uri): LibraryBackupSummary

    suspend fun needsBackup(directory: Uri): Boolean

    /** Null indicates an empty library or an unchanged automatic snapshot. */
    suspend fun saveArchive(
        directory: Uri,
        onlyChanged: Boolean,
        keep: Int = 1,
        required: Set<String> = emptySet(),
        onBytes: (Long, Long) -> Unit = { _, _ -> },
        progress: suspend (Long) -> Unit = {},
    ): LibraryBackupSummary?

    suspend fun restore(
        source: Uri,
        merge: Boolean = true,
        preview: RestorePreview? = null,
    ): LibraryRestoreSummary
}

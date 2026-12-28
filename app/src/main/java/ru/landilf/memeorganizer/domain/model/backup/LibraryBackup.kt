package ru.landilf.memeorganizer.domain.model.backup

data class LibraryBackupSummary(val memeCount: Int, val albumCount: Int)

data class LibraryRestoreSummary(val memeCount: Int, val albumCount: Int, val repaired: Int = 0)

data class RestorePreview(
    val archive: LibraryBackupSummary,
    val current: LibraryBackupSummary,
    val trash: Int,
    val missing: Int,
    val createdAt: Long,
    val archiveRevision: String,
    val currentRevision: String,
    val repairable: Int = 0,
)

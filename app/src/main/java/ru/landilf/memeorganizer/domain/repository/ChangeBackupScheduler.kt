package ru.landilf.memeorganizer.domain.repository

fun interface ChangeBackupScheduler {
    /** Wait for registration when enabled. Report scheduling errors separately from the edit. */
    suspend fun afterChanges()
}

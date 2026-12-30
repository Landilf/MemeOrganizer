package ru.landilf.memeorganizer.data.storage

import android.content.Context
import android.os.Process
import android.os.SystemClock
import androidx.room.withTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.data.backup.backupOperations
import ru.landilf.memeorganizer.data.logging.DebugLogExporter
import ru.landilf.memeorganizer.data.ml.GitHubModelUpdater
import ru.landilf.memeorganizer.data.search.QueryEmbeddingCache
import ru.landilf.memeorganizer.data.storage.database.AppDatabase
import ru.landilf.memeorganizer.data.thumbnail.ThumbnailCache
import ru.landilf.memeorganizer.data.update.appUpdateFiles

internal class IndexingInProgress : IllegalStateException()

internal suspend fun AppDatabase.clearSearchData() = withTransaction {
    if (mediaIndexingDao().hasScheduledWork()) throw IndexingInProgress()
    textEmbeddingDao().deleteAll()
    extractedTextChunkDao().deleteAll()
    mediaIndexingDao().clearStatuses()
}

internal class StorageManager
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val database: AppDatabase,
    private val thumbnails: ThumbnailCache,
    private val updater: GitHubModelUpdater,
    private val logs: DebugLogExporter,
    private val queries: QueryEmbeddingCache,
) {
    private fun storage() =
        StorageFiles(
            context.filesDir,
            context.cacheDir,
            requireNotNull(context.getDatabasePath("meme_organizer.db").parentFile),
            System.currentTimeMillis() -
                (SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()),
        )

    suspend fun report(): StorageReport =
        withContext(Dispatchers.IO) {
            val index =
                database.textEmbeddingDao().payloadBytes() +
                    database.extractedTextChunkDao().payloadBytes()
            storage().report(index, database.lightLogDao().payloadBytes())
        }

    suspend fun clear(group: StorageGroup, report: StorageReport) =
        withContext(Dispatchers.IO) {
            when (group) {
                StorageGroup.SafetyCopy,
                StorageGroup.Installers -> {
                    val lock = if (group == StorageGroup.SafetyCopy) backupOperations else appUpdateFiles
                    if (!lock.tryLock()) throw StorageChanged()
                    try {
                        storage().clearConfirmed(group, report)
                    } finally {
                        lock.unlock()
                    }
                }
                StorageGroup.Logs -> logs.clearLogs()
                StorageGroup.Index -> {
                    database.clearSearchData()
                    queries.clear()
                }
                StorageGroup.Downloads -> updater.clearPartialDownloads(storage().candidates(group))
                StorageGroup.Thumbnails ->
                    storage().candidates(group).forEach { thumbnails.clearFile(it) }
                StorageGroup.Playback,
                StorageGroup.Temporary ->
                    storage().candidates(group).forEach { check(it.delete() || !it.exists()) }
                else -> error("Protected storage group")
            }
        }
}

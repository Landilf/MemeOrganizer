package ru.landilf.memeorganizer.data.backup

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.room.withTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.data.storage.dao.AlbumDao
import ru.landilf.memeorganizer.data.storage.dao.MemeDao
import ru.landilf.memeorganizer.data.storage.dao.TagDao
import ru.landilf.memeorganizer.data.storage.database.AppDatabase
import ru.landilf.memeorganizer.domain.model.backup.LibraryBackupSummary
import ru.landilf.memeorganizer.domain.model.backup.LibraryRestoreSummary
import ru.landilf.memeorganizer.domain.model.backup.RestorePreview
import ru.landilf.memeorganizer.domain.model.settings.DEFAULT_BACKUP_LOCATION
import ru.landilf.memeorganizer.domain.model.settings.DEFAULT_BACKUP_PATH
import ru.landilf.memeorganizer.domain.repository.LibraryBackupRepository
import ru.landilf.memeorganizer.domain.repository.MemeThumbnailRepository

// Imports and permanent deletions must never write through a directory swap.
internal val libraryFiles = Mutex()
internal val backupOperations = Mutex()

@Singleton
class LibraryBackupRepositoryImpl
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val database: AppDatabase,
    memeDao: MemeDao,
    tagDao: TagDao,
    albumDao: AlbumDao,
    thumbnailRepository: MemeThumbnailRepository,
) : LibraryBackupRepository {
    private val published by lazy {
        context.getSharedPreferences("published_backup", Context.MODE_PRIVATE)
    }

    private val snapshots = LibrarySnapshotStore(memeDao, tagDao, albumDao)
    private val restoreCoordinator =
        LibraryRestoreCoordinator(context, database, memeDao, snapshots, thumbnailRepository) {
            check(published.edit().clear().commit())
        }

    override suspend fun prepareManualBackupFolder() {
        withContext(Dispatchers.IO) {
            val folder = File(Environment.getExternalStorageDirectory(), DEFAULT_BACKUP_PATH)
            if (folder.isDirectory || folder.mkdirs() || folder.isDirectory) return@withContext
            if (Build.VERSION.SDK_INT < 29) error("Cannot create the manual backup folder")
            PublishedBackup(context, published).prepareFolderViaMediaStore()
        }
    }

    override suspend fun create(destination: Uri): LibraryBackupSummary =
        backupOperations.withLock {
            withContext(Dispatchers.IO) {
                val snapshot = database.withTransaction { snapshots.createSnapshot() }
                require(snapshot.memes.isNotEmpty())
                context.contentResolver.writeVerifiedBackup(destination) {
                    writeArchive(mediaDirectory, it, snapshot)
                }
                LibraryBackupSummary(snapshot.memes.size, snapshot.albums.size)
            }
        }

    override suspend fun safetyCopy(): Uri? = restoreCoordinator.safetyCopy()

    override suspend fun preview(source: Uri): RestorePreview = restoreCoordinator.preview(source)

    override suspend fun restore(
        source: Uri,
        merge: Boolean,
        preview: RestorePreview?,
    ): LibraryRestoreSummary = restoreCoordinator.restore(source, merge, preview)

    override suspend fun needsBackup(directory: Uri): Boolean =
        // An edit can revert to the old revision while a different snapshot replaces it.
        backupOperations.withLock {
            withContext(Dispatchers.IO) {
                val snapshot = database.withTransaction { snapshots.createSnapshot() }
                snapshot.memes.isNotEmpty() && !isCurrent(directory, snapshot.revision())
            }
        }

    private fun isCurrent(directory: Uri, revision: String, verify: Boolean = false): Boolean {
        val key = if (directory.toString() == DEFAULT_BACKUP_LOCATION) "" else ":$directory"
        if (published.getString("revision$key", null) != revision) return false
        return runCatching {
                if (directory.toString() == DEFAULT_BACKUP_LOCATION && Build.VERSION.SDK_INT >= 29)
                    PublishedBackup(context, published).exists(verify)
                else TreeBackup(context, directory, published).exists(verify)
            }
            .getOrDefault(false)
    }

    override suspend fun saveArchive(
        directory: Uri,
        onlyChanged: Boolean,
        keep: Int,
        required: Set<String>,
        onBytes: (Long, Long) -> Unit,
        progress: suspend (Long) -> Unit,
    ): LibraryBackupSummary? =
        backupOperations.withLock {
            withContext(Dispatchers.IO) {
                val snapshot = database.withTransaction { snapshots.createSnapshot() }
                if (snapshot.memes.isEmpty()) return@withContext null
                require(snapshot.memes.mapTo(hashSetOf()) { it.contentHash }.containsAll(required))
                val revision = snapshot.revision()
                val bytes =
                    snapshot.memes.sumOf { File(mediaDirectory, it.storedFileName).length() }
                progress(bytes)
                val job = currentCoroutineContext()
                var done = 0L
                val write: (java.io.OutputStream) -> Unit = { out ->
                    writeArchive(mediaDirectory, out, snapshot) { n ->
                        job.ensureActive()
                        done += n
                        onBytes(done, bytes)
                    }
                }
                if (onlyChanged && isCurrent(directory, revision, verify = true))
                    return@withContext null
                if (directory.toString() == DEFAULT_BACKUP_LOCATION) {
                    if (Environment.getExternalStorageDirectory().usableSpace in 1..bytes)
                        throw java.io.IOException("Insufficient space")
                    if (Build.VERSION.SDK_INT < 29)
                        throw IllegalStateException("Default backup location requires Android 10")
                    PublishedBackup(context, published)
                        .publish(keep, snapshot.memes.size, revision, write)
                } else {
                    TreeBackup(context, directory, published)
                        .publish(keep, snapshot.memes.size, revision, write)
                }
                LibraryBackupSummary(snapshot.memes.size, snapshot.albums.size)
            }
        }

    private val mediaDirectory: File
        get() = File(context.filesDir, "memes")
}

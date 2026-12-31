package ru.landilf.memeorganizer.data.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.util.UUID
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.data.storage.dao.MemeDao
import ru.landilf.memeorganizer.data.storage.database.AppDatabase
import ru.landilf.memeorganizer.domain.model.backup.LibraryRestoreSummary
import ru.landilf.memeorganizer.domain.model.backup.RestorePreview
import ru.landilf.memeorganizer.domain.repository.MemeThumbnailRepository

internal class LibraryRestoreCoordinator(
    private val context: Context,
    private val database: AppDatabase,
    private val memeDao: MemeDao,
    private val snapshots: LibrarySnapshotStore,
    private val thumbnailRepository: MemeThumbnailRepository,
    private val clearPublishedBackup: () -> Unit,
) {
    private val safety
        get() = File(context.filesDir, "before-restore.zip")

    suspend fun safetyCopy(): Uri? =
        withContext(Dispatchers.IO) { safety.takeIf { it.isFile }?.let(Uri::fromFile) }

    private fun saveSafety(snapshot: LibraryBackupSnapshot) {
        if (snapshot.memes.isEmpty() && snapshot.albums.isEmpty()) return
        val pending = File(context.filesDir, "before-restore.tmp")
        check(
            context.filesDir.usableSpace >
                snapshot.memes.sumOf { File(mediaDirectory, it.storedFileName).length() }
        )
        try {
            pending.outputStream().buffered().use { writeArchive(mediaDirectory, it, snapshot) }
            ZipFile(pending).use { verifyBackup(it) }
            check(pending.renameTo(safety))
        } finally {
            pending.delete()
        }
    }

    // Only read files shared with the archive. Never hash a library inside a Room transaction.
    private suspend fun damagedFiles(
        archive: LibraryBackupSnapshot,
        local: Map<String, String>,
    ): Map<String, String> {
        val job = currentCoroutineContext()
        val damaged = mutableMapOf<String, String>()
        for (meme in archive.memes) {
            job.ensureActive()
            val name = local[meme.contentHash] ?: continue
            val file = File(mediaDirectory, name)
            if (
                Files.notExists(file.toPath(), NOFOLLOW_LINKS) ||
                    file.inputStream().use { it.digestBytes { job.ensureActive() }.hex() } !=
                        meme.contentHash
            ) {
                damaged[meme.contentHash] = name
            }
        }
        return damaged
    }

    suspend fun preview(source: Uri): RestorePreview =
        backupOperations.withLock { inspectArchive(source) }

    private suspend fun inspectArchive(source: Uri): RestorePreview =
        withContext(Dispatchers.IO) {
            val archive = copyArchiveToCache(source)
            try {
                var date = 0L
                val snapshot = ZipFile(archive).use { zip -> readSnapshot(zip) { date = it } }
                val (preview, local) =
                    database.withTransaction { snapshots.describe(snapshot, date) to localMedia() }
                preview.copy(repairable = damagedFiles(snapshot, local).size)
            } finally {
                archive.delete()
            }
        }

    private suspend fun localMedia() =
        memeDao.includingTrash().associate { it.contentHash to it.storedFileName }

    suspend fun restore(
        source: Uri,
        merge: Boolean,
        preview: RestorePreview?,
    ): LibraryRestoreSummary =
        backupOperations.withLock {
            withContext(Dispatchers.IO) {
                context.filesDir
                    .listFiles()
                    ?.filter { it.name.matches(Regex("""[.]restore-[0-9a-f-]{36}""")) }
                    ?.forEach { it.deleteRecursively() }
                val archive = copyArchiveToCache(source)
                val stagingRoot = File(context.filesDir, ".restore-${UUID.randomUUID()}")
                try {
                    val candidate = File(stagingRoot, "memes")

                    val (snapshot, repairs) = stageArchive(archive, candidate, merge, preview)
                    val result =
                        libraryFiles.withLock {
                            currentCoroutineContext().ensureActive()
                            val recovery = LibraryMergeRecovery(context.filesDir)
                            recovery.recover(database.openHelper.writableDatabase)
                            if (merge) {
                                mergeLibrary(snapshot, candidate, repairs, recovery)
                            } else {
                                replaceWithSafetyCopy(snapshot, candidate, preview)
                            }
                        }
                    try {
                        thumbnailRepository.scheduleAfterRestore()
                    } catch (error: Exception) {
                        AppLogger.app {
                            "backup.restore.thumbnail_schedule_failed type=${error.javaClass.simpleName}"
                        }
                    }
                    result
                } finally {
                    archive.delete()
                    stagingRoot.deleteRecursively()
                }
            }
        }

    private suspend fun stageArchive(
        archive: File,
        candidate: File,
        merge: Boolean,
        preview: RestorePreview?,
    ): Pair<LibraryBackupSnapshot, Map<String, String>> {
        val job = currentCoroutineContext()
        val local = if (merge) localMedia() else emptyMap()
        return ZipFile(archive).use { zip ->
            val original = readSnapshot(zip)
            if (preview != null) require(original.revision() == preview.archiveRevision)
            val damaged = damagedFiles(original, local)
            val known = local.keys - damaged.keys
            stageBackup(zip, candidate, original, known) { job.ensureActive() } to damaged
        }
    }

    private suspend fun replaceWithSafetyCopy(
        snapshot: LibraryBackupSnapshot,
        candidate: File,
        preview: RestorePreview?,
    ): LibraryRestoreSummary {
        require(snapshot.memes.isNotEmpty())
        val before =
            database.withTransaction {
                if (preview != null)
                    check(snapshots.describe(snapshot).currentRevision == preview.currentRevision)
                snapshots.createSnapshot(true)
            }
        saveSafety(before)
        currentCoroutineContext().ensureActive()
        withContext(NonCancellable) {
            clearPublishedBackup()
            replaceLibrary(snapshot, candidate, before)
        }
        return LibraryRestoreSummary(snapshot.memes.size, snapshot.albums.size)
    }

    private suspend fun mergeLibrary(
        snapshot: LibraryBackupSnapshot,
        candidate: File,
        repairs: Map<String, String>,
        recovery: LibraryMergeRecovery,
    ): LibraryRestoreSummary =
        withContext(NonCancellable) {
            val sqlite = database.openHelper.writableDatabase
            try {
                database.withTransaction {
                    val existing = memeDao.includingTrash().associateBy { it.contentHash }
                    val additions = snapshot.onlyMissing(existing.keys)
                    val replacements =
                        snapshot.memes.filter { meme ->
                            val previous = repairs[meme.contentHash]
                            previous != null &&
                                existing[meme.contentHash]?.storedFileName == previous
                        }
                    val moves =
                        additions.memes.map {
                            LibraryMergeRecovery.Move(it.storedFileName, it.contentHash)
                        } +
                            replacements.map {
                                LibraryMergeRecovery.Move(
                                    it.storedFileName,
                                    it.contentHash,
                                    repairs[it.contentHash],
                                )
                            }
                    recovery.publish(candidate, moves)
                    for (meme in replacements) {
                        val row = existing.getValue(meme.contentHash)
                        check(
                            memeDao.replaceMediaFile(
                                row.id,
                                row.storedFileName,
                                meme.storedFileName,
                            ) == 1
                        )
                    }
                    snapshots.insertSnapshot(additions)
                    LibraryRestoreSummary(
                        additions.memes.size,
                        additions.albums.size,
                        replacements.size,
                    )
                }
            } finally {
                recovery.tryCleanup(sqlite)
            }
        }

    private suspend fun copyArchiveToCache(source: Uri): File {
        val target = File.createTempFile("library-backup-", ".zip", context.cacheDir)
        try {
            context.contentResolver.openInputStream(source)?.use { input ->
                val job = currentCoroutineContext()
                target.outputStream().buffered().use { out ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        job.ensureActive()
                        val size = input.read(buffer)
                        if (size < 0) break
                        out.write(buffer, 0, size)
                    }
                }
            } ?: error("Cannot open backup archive")
        } catch (error: Exception) {
            target.delete()
            throw error
        }
        return target
    }

    private suspend fun replaceLibrary(
        snapshot: LibraryBackupSnapshot,
        candidateMediaDirectory: File,
        before: LibraryBackupSnapshot,
    ) {
        val recovery = LibraryRestoreRecovery(context)
        val sqlite = database.openHelper.writableDatabase
        recovery.recover(sqlite)
        val hadPreviousDirectory = mediaDirectory.exists()
        val restoreId = recovery.begin(hadPreviousDirectory)
        try {
            if (hadPreviousDirectory) recovery.movePrevious()
            check(candidateMediaDirectory.renameTo(mediaDirectory)) {
                "Cannot activate restored media"
            }
            database.withTransaction {
                check(snapshots.createSnapshot(true) == before) { "Library changed during restore" }
                database.mediaIndexingRunDao().cancelActive(System.currentTimeMillis())
                snapshots.replace(snapshot)
                recovery.markCommitted(sqlite, restoreId)
            }
        } catch (error: Exception) {
            try {
                recovery.recover(sqlite)
            } catch (recoveryError: Exception) {
                error.addSuppressed(recoveryError)
            }
            throw error
        }
        recovery.recover(sqlite)
    }

    private val mediaDirectory: File
        get() = File(context.filesDir, "memes")
}

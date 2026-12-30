package ru.landilf.memeorganizer.data.backup

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.room.withTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.data.storage.dao.AlbumDao
import ru.landilf.memeorganizer.data.storage.dao.MemeDao
import ru.landilf.memeorganizer.data.storage.dao.TagDao
import ru.landilf.memeorganizer.data.storage.database.AppDatabase
import ru.landilf.memeorganizer.data.storage.entities.album.AlbumEntity
import ru.landilf.memeorganizer.data.storage.entities.album.AlbumMemeEntity
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeEntity
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeTagEntity
import ru.landilf.memeorganizer.data.storage.entities.meme.TagEntity
import ru.landilf.memeorganizer.domain.model.album.AlbumNameRules
import ru.landilf.memeorganizer.domain.model.backup.LibraryBackupSummary
import ru.landilf.memeorganizer.domain.model.backup.LibraryRestoreSummary
import ru.landilf.memeorganizer.domain.model.backup.RestorePreview
import ru.landilf.memeorganizer.domain.model.meme.MemeTextRules
import ru.landilf.memeorganizer.domain.model.settings.DEFAULT_BACKUP_LOCATION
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
    private val memeDao: MemeDao,
    private val tagDao: TagDao,
    private val albumDao: AlbumDao,
    private val thumbnailRepository: MemeThumbnailRepository,
) : LibraryBackupRepository {
    private val published by lazy {
        context.getSharedPreferences("published_backup", Context.MODE_PRIVATE)
    }

    override suspend fun create(destination: Uri): LibraryBackupSummary =
        backupOperations.withLock {
            withContext(Dispatchers.IO) {
                val snapshot = database.withTransaction { createSnapshot() }
                require(snapshot.memes.isNotEmpty())
                context.contentResolver.writeVerifiedBackup(destination) {
                    writeArchive(it, snapshot)
                }
                LibraryBackupSummary(snapshot.memes.size, snapshot.albums.size)
            }
        }

    private val safety
        get() = File(context.filesDir, "before-restore.zip")

    override suspend fun safetyCopy(): Uri? =
        withContext(Dispatchers.IO) { safety.takeIf { it.isFile }?.let(Uri::fromFile) }

    private fun saveSafety(snapshot: LibraryBackupSnapshot) {
        if (snapshot.memes.isEmpty() && snapshot.albums.isEmpty()) return
        val pending = File(context.filesDir, "before-restore.tmp")
        check(
            context.filesDir.usableSpace >
                snapshot.memes.sumOf { File(mediaDirectory, it.storedFileName).length() }
        )
        try {
            pending.outputStream().buffered().use { writeArchive(it, snapshot) }
            ZipFile(pending).use { verifyBackup(it) }
            check(pending.renameTo(safety))
        } finally {
            pending.delete()
        }
    }

    private suspend fun describe(
        snapshot: LibraryBackupSnapshot,
        createdAt: Long = 0,
    ): RestorePreview {
        val active = createSnapshot()
        val all = createSnapshot(true)
        val hashes = all.memes.mapTo(hashSetOf()) { it.contentHash }
        return RestorePreview(
            LibraryBackupSummary(snapshot.memes.size, snapshot.albums.size),
            LibraryBackupSummary(active.memes.size, active.albums.size),
            hashes.size - active.memes.size,
            snapshot.memes.count { it.contentHash !in hashes },
            createdAt,
            snapshot.revision(),
            active.revision() + all.revision(),
        )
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

    override suspend fun preview(source: Uri): RestorePreview =
        backupOperations.withLock { inspectArchive(source) }

    private suspend fun inspectArchive(source: Uri): RestorePreview =
        withContext(Dispatchers.IO) {
            val archive = copyArchiveToCache(source)
            try {
                var date = 0L
                val snapshot = ZipFile(archive).use { zip -> readSnapshot(zip) { date = it } }
                val (preview, local) =
                    database.withTransaction {
                        describe(snapshot, date) to
                            memeDao.includingTrash().associate {
                                it.contentHash to it.storedFileName
                            }
                    }
                preview.copy(repairable = damagedFiles(snapshot, local).size)
            } finally {
                archive.delete()
            }
        }

    override suspend fun needsBackup(directory: Uri): Boolean =
        // An edit can revert to the old revision while a different snapshot replaces it.
        backupOperations.withLock {
            withContext(Dispatchers.IO) {
                val snapshot = database.withTransaction { createSnapshot() }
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
                val snapshot = database.withTransaction { createSnapshot() }
                if (snapshot.memes.isEmpty()) return@withContext null
                require(snapshot.memes.mapTo(hashSetOf()) { it.contentHash }.containsAll(required))
                val revision = snapshot.revision()
                val bytes =
                    snapshot.memes.sumOf { File(mediaDirectory, it.storedFileName).length() }
                progress(bytes)
                val job = currentCoroutineContext()
                var done = 0L
                val write: (java.io.OutputStream) -> Unit = { out ->
                    writeArchive(out, snapshot) { n ->
                        job.ensureActive()
                        done += n
                        onBytes(done, bytes)
                    }
                }
                if (onlyChanged && isCurrent(directory, revision, verify = true))
                    return@withContext null
                if (directory.toString() == DEFAULT_BACKUP_LOCATION) {
                    if (
                        android.os.Environment.getExternalStorageDirectory().usableSpace in 1..bytes
                    )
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

    override suspend fun restore(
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
                    val job = currentCoroutineContext()
                    val local =
                        if (merge)
                            memeDao.includingTrash().associate {
                                it.contentHash to it.storedFileName
                            }
                        else emptyMap()
                    val (snapshot, repairs) =
                        ZipFile(archive).use { zip ->
                            val original = readSnapshot(zip)
                            if (preview != null)
                                require(original.revision() == preview.archiveRevision)
                            val damaged = damagedFiles(original, local)
                            val known = local.keys - damaged.keys
                            stageBackup(zip, candidate, original, known) { job.ensureActive() } to
                                damaged
                        }
                    val result =
                        libraryFiles.withLock {
                            currentCoroutineContext().ensureActive()
                            val recovery = LibraryMergeRecovery(context.filesDir)
                            recovery.recover(database.openHelper.writableDatabase)
                            if (merge) {
                                mergeLibrary(snapshot, candidate, repairs, recovery)
                            } else {
                                require(snapshot.memes.isNotEmpty())
                                val before =
                                    database.withTransaction {
                                        if (preview != null)
                                            check(
                                                describe(snapshot).currentRevision ==
                                                    preview.currentRevision
                                            )
                                        createSnapshot(true)
                                    }
                                saveSafety(before)
                                currentCoroutineContext().ensureActive()
                                withContext(NonCancellable) {
                                    check(published.edit().clear().commit())
                                    replaceLibrary(snapshot, candidate, before)
                                }
                                LibraryRestoreSummary(snapshot.memes.size, snapshot.albums.size)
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
                    insertSnapshot(additions)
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

    private suspend fun createSnapshot(includeTrash: Boolean = false): LibraryBackupSnapshot {
        val memes = if (includeTrash) memeDao.includingTrash() else memeDao.getAll()
        val tagsByMemeId = tagDao.getAllMemeTags().groupBy({ it.memeId }, { it.name })
        val albums = albumDao.getAll()
        val memeHashById = memes.associate { it.id to it.contentHash }
        val albumMemeHashes =
            (if (includeTrash) albumDao.allLinksIncludingTrash() else albumDao.getAllMemeLinks())
                .groupBy({ it.albumId }, { link -> requireNotNull(memeHashById[link.memeId]) })
        return LibraryBackupSnapshot(
            memes =
                memes.map { meme ->
                    BackupMeme(
                        contentHash = meme.contentHash,
                        fileName = meme.fileName,
                        mediaType = meme.mediaType,
                        mimeType = meme.mimeType,
                        addedAtMillis = meme.addedAtMillis,
                        description = meme.description,
                        tags = tagsByMemeId[meme.id].orEmpty(),
                        isFavorite = meme.isFavorite,
                        lastUsedAtMillis = meme.lastUsedAtMillis,
                        usageCount = meme.usageCount,
                        storedFileName = meme.storedFileName,
                    )
                },
            albums =
                albums.map { album ->
                    BackupAlbum(
                        name = album.name,
                        createdAtMillis = album.createdAtMillis,
                        hideFromHome = album.hideFromHome,
                        memeHashes = albumMemeHashes[album.id].orEmpty(),
                    )
                },
        )
    }

    private fun writeArchive(
        output: java.io.OutputStream,
        snapshot: LibraryBackupSnapshot,
        advance: (Int) -> Unit = {},
    ) {
        ZipOutputStream(output).use { zip ->
            zip.setLevel(java.util.zip.Deflater.BEST_SPEED)
            zip.writeTextEntry(MANIFEST_ENTRY, snapshot.toJson().toString())
            snapshot.memes.forEach { meme ->
                val media = File(mediaDirectory, meme.storedFileName)
                check(media.isFile) { "Media file is missing: ${meme.contentHash}" }
                zip.writeFileEntry(mediaEntryName(meme.contentHash), media, advance)
            }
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
                check(createSnapshot(true) == before) { "Library changed during restore" }
                database.mediaIndexingRunDao().cancelActive(System.currentTimeMillis())
                albumDao.deleteAll()
                memeDao.deleteAll()
                tagDao.deleteAll()

                insertSnapshot(snapshot)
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

    private suspend fun insertSnapshot(snapshot: LibraryBackupSnapshot) {
        val restoredMemes =
            snapshot.memes.map { meme ->
                MemeEntity(
                    fileName = meme.fileName,
                    mediaType = meme.mediaType,
                    mimeType = meme.mimeType,
                    addedAtMillis = meme.addedAtMillis,
                    contentHash = meme.contentHash,
                    storedFileName = meme.storedFileName,
                    description = meme.description,
                    isFavorite = meme.isFavorite,
                    lastUsedAtMillis = meme.lastUsedAtMillis,
                    usageCount = meme.usageCount,
                )
            }
        val restoredIds = memeDao.insertAll(restoredMemes)
        val memeIdByHash = snapshot.memes.map { it.contentHash }.zip(restoredIds).toMap()
        val tagIdByNormalizedName = mutableMapOf<String, Long>()
        snapshot.memes.forEach { meme ->
            val memeId = requireNotNull(memeIdByHash[meme.contentHash])
            meme.tags.forEach { name ->
                val normalized = MemeTextRules.normalizeTag(name)
                val tagId =
                    tagIdByNormalizedName.getOrPut(normalized) {
                        tagDao.findByName(normalized)?.id
                            ?: tagDao.insertTag(TagEntity(name = name, normalizedName = normalized))
                    }
                tagDao.insertLink(MemeTagEntity(memeId, tagId))
            }
        }
        val albums = albumDao.getAll().associateBy { it.normalizedName }
        snapshot.albums.forEach { album ->
            val albumId =
                albums[AlbumNameRules.normalize(album.name)]?.id
                    ?: albumDao.insert(
                        AlbumEntity(
                            name = album.name,
                            normalizedName = AlbumNameRules.normalize(album.name),
                            createdAtMillis = album.createdAtMillis,
                            hideFromHome = album.hideFromHome,
                        )
                    )
            check(albumId != -1L) { "Cannot restore album: ${album.name}" }
            albumDao.insertMemeLinks(
                album.memeHashes.map { hash ->
                    AlbumMemeEntity(albumId, requireNotNull(memeIdByHash[hash]))
                }
            )
        }
    }

    private fun ZipOutputStream.writeTextEntry(name: String, value: String) {
        putNextEntry(ZipEntry(name))
        val bytes = value.toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_MANIFEST_BYTES)
        write(bytes)
        closeEntry()
    }

    private fun ZipOutputStream.writeFileEntry(name: String, file: File, advance: (Int) -> Unit) {
        putNextEntry(ZipEntry(name))
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered().use { input ->
                val buffer = ByteArray(65536)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                    write(buffer, 0, n)
                    advance(n)
                }
            }
            check(mediaEntryName(digest.digest().hex()) == name) { "Media hash mismatch" }
        } finally {
            closeEntry()
        }
    }

    private val mediaDirectory: File
        get() = File(context.filesDir, "memes")
}

package ru.landilf.memeorganizer.data.backup

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.room.withTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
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
import ru.landilf.memeorganizer.domain.model.meme.MemeTextRules
import ru.landilf.memeorganizer.domain.repository.LibraryBackupRepository
import ru.landilf.memeorganizer.domain.repository.MemeThumbnailRepository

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
    private val automaticBackupMutex = Mutex()
    private val restoreMutex = Mutex()

    override suspend fun create(destination: Uri): LibraryBackupSummary =
        withContext(Dispatchers.IO) {
            val snapshot = database.withTransaction { createSnapshot() }
            context.contentResolver.openOutputStream(destination)?.buffered()?.use { output ->
                writeArchive(output, snapshot)
            } ?: error("Cannot open backup destination")
            LibraryBackupSummary(snapshot.memes.size, snapshot.albums.size)
        }

    override suspend fun createInDirectory(directory: Uri): LibraryBackupSummary =
        automaticBackupMutex.withLock {
            withContext(Dispatchers.IO) {
                val snapshot = database.withTransaction { createSnapshot() }
                val parent =
                    requireNotNull(DocumentFile.fromTreeUri(context, directory)) {
                        "Cannot open backup directory"
                    }
                check(parent.exists() && parent.canWrite()) { "Backup directory is unavailable" }
                recoverAutomaticBackup(parent)
                val destination =
                    requireNotNull(
                        parent.createFile("application/zip", AUTOMATIC_BACKUP_TEMP_FILE_NAME)
                    ) {
                        "Cannot create automatic backup"
                    }
                check(destination.name == AUTOMATIC_BACKUP_TEMP_FILE_NAME)
                val digest = MessageDigest.getInstance("SHA-256")
                context.contentResolver.openOutputStream(destination.uri)?.use { output ->
                    writeArchive(DigestOutputStream(output, digest).buffered(), snapshot)
                } ?: error("Cannot open automatic backup destination")
                val expected = digest.digest()
                verifyCopy(destination, expected)
                replaceAutomaticBackup(parent, destination, expected)
                LibraryBackupSummary(snapshot.memes.size, snapshot.albums.size)
            }
        }

    /** Finalizes a completed staged archive after an interrupted replacement. */
    private fun recoverAutomaticBackup(parent: DocumentFile) {
        val current = parent.findFile(AUTOMATIC_BACKUP_FILE_NAME)
        val staged = parent.findFile(AUTOMATIC_BACKUP_TEMP_FILE_NAME)
        val legacyPrevious = parent.findFile(LEGACY_AUTOMATIC_BACKUP_PREVIOUS_FILE_NAME)
        if (staged == null && legacyPrevious == null) return
        // Either file may be truncated after process death. Never discard the only valid one.
        if (current != null && verifiedArchive(current) != null) {
            staged?.let { check(it.delete()) }
            legacyPrevious?.let { check(it.delete()) }
            return
        }
        for (candidate in listOfNotNull(staged, legacyPrevious)) {
            val digest = verifiedArchive(candidate) ?: continue
            replaceAutomaticBackup(parent, candidate, digest)
            if (candidate != staged) staged?.let { check(it.delete()) }
            if (candidate != legacyPrevious) legacyPrevious?.let { check(it.delete()) }
            return
        }
        // A failed first write has no primary to recover. Allow a fresh attempt.
        if (current == null && legacyPrevious == null && staged != null) {
            check(staged.delete())
            return
        }
        error("No verified automatic backup available")
    }

    private fun verifiedArchive(document: DocumentFile): ByteArray? {
        val archive = copyArchiveToCache(document.uri)
        return try {
            ZipFile(archive).use { verifyBackup(it) }
            archive.inputStream().buffered().use { it.digestBytes() }
        } catch (_: java.util.zip.ZipException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: IllegalStateException) {
            null
        } catch (_: org.json.JSONException) {
            null
        } finally {
            archive.delete()
        }
    }

    private fun verifyCopy(document: DocumentFile, expected: ByteArray) {
        val actual = requireNotNull(context.contentResolver.openInputStream(document.uri))
            .buffered().use { it.digestBytes() }
        check(actual.contentEquals(expected)) { "Automatic backup verification failed" }
    }

    /**
     * Some SAF providers do not implement document renaming. A completed staged archive therefore
     * remains available until its bytes have been copied into a newly created primary document.
     */
    private fun replaceAutomaticBackup(parent: DocumentFile, destination: DocumentFile, expected: ByteArray) {
        parent.findFile(AUTOMATIC_BACKUP_FILE_NAME)?.let { current ->
            check(current.delete()) { "Cannot replace automatic backup" }
        }
        copyStagedBackupToPrimary(parent, destination, expected)
        check(destination.delete()) { "Cannot remove temporary automatic backup" }
    }

    private fun copyStagedBackupToPrimary(parent: DocumentFile, staged: DocumentFile, expected: ByteArray) {
        val primary =
            requireNotNull(parent.createFile("application/zip", AUTOMATIC_BACKUP_FILE_NAME)) {
                "Cannot create automatic backup destination"
            }
        try {
            check(primary.name == AUTOMATIC_BACKUP_FILE_NAME) {
                "Cannot create automatic backup with the expected name"
            }
            val input =
                requireNotNull(context.contentResolver.openInputStream(staged.uri)) {
                    "Cannot open temporary automatic backup"
                }
            input.buffered().use { source ->
                context.contentResolver
                    .openOutputStream(primary.uri)
                    ?.buffered()
                    ?.use(source::copyTo) ?: error("Cannot open automatic backup destination")
            }
            verifyCopy(primary, expected)
        } catch (error: Exception) {
            primary.delete()
            throw error
        }
    }

    override suspend fun restore(source: Uri): LibraryRestoreSummary =
        restoreMutex.withLock {
            withContext(Dispatchers.IO) {
                val archive = copyArchiveToCache(source)
                val stagingRoot = File(context.filesDir, ".restore-${UUID.randomUUID()}")
                try {
                    ZipFile(archive).use { zip ->
                        val candidateMediaDirectory = File(stagingRoot, "memes")
                        val snapshot = stageBackup(zip, candidateMediaDirectory)
                        withContext(NonCancellable) {
                            replaceLibrary(snapshot, candidateMediaDirectory)
                            try {
                                thumbnailRepository.scheduleAfterRestore()
                            } catch (error: Exception) {
                                AppLogger.app {
                                    "backup.restore.thumbnail_schedule_failed type=${error.javaClass.simpleName}"
                                }
                            }
                        }
                        LibraryRestoreSummary(snapshot.memes.size, snapshot.albums.size)
                    }
                } finally {
                    archive.delete()
                    stagingRoot.deleteRecursively()
                }
            }
        }

    private suspend fun createSnapshot(): LibraryBackupSnapshot {
        val memes = memeDao.getAll()
        val tagsByMemeId = tagDao.getAllMemeTags().groupBy({ it.memeId }, { it.name })
        val albums = albumDao.getAll()
        val memeHashById = memes.associate { it.id to it.contentHash }
        val albumMemeHashes =
            albumDao
                .getAllMemeLinks()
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
                        memeHashes = albumMemeHashes[album.id].orEmpty(),
                    )
                },
        )
    }

    private fun writeArchive(output: java.io.OutputStream, snapshot: LibraryBackupSnapshot) {
        ZipOutputStream(output).use { zip ->
            zip.writeTextEntry(MANIFEST_ENTRY, snapshot.toJson().toString())
            snapshot.memes.forEach { meme ->
                val media = File(mediaDirectory, meme.storedFileName)
                check(media.isFile) { "Media file is missing: ${meme.contentHash}" }
                zip.writeFileEntry(mediaEntryName(meme.contentHash), media)
            }
        }
    }

    private fun copyArchiveToCache(source: Uri): File {
        val target = File.createTempFile("library-backup-", ".zip", context.cacheDir)
        try {
            context.contentResolver.openInputStream(source)?.use { input ->
                target.outputStream().buffered().use(input::copyTo)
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
                database.mediaIndexingRunDao().cancelActive(System.currentTimeMillis())
                albumDao.deleteAll()
                memeDao.deleteAll()
                tagDao.deleteAll()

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
                                tagDao.insertTag(
                                    TagEntity(name = name, normalizedName = normalized)
                                )
                            }
                        tagDao.insertLink(MemeTagEntity(memeId, tagId))
                    }
                }
                snapshot.albums.forEach { album ->
                    val albumId =
                        albumDao.insert(
                            AlbumEntity(
                                name = album.name,
                                normalizedName = AlbumNameRules.normalize(album.name),
                                createdAtMillis = album.createdAtMillis,
                            )
                        )
                    check(albumId != -1L) { "Cannot restore album: ${album.name}" }
                    albumDao.insertMemeLinks(
                        album.memeHashes.map { hash ->
                            AlbumMemeEntity(albumId, requireNotNull(memeIdByHash[hash]))
                        }
                    )
                }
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

    private fun ZipOutputStream.writeTextEntry(name: String, value: String) {
        putNextEntry(ZipEntry(name))
        write(value.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private fun ZipOutputStream.writeFileEntry(name: String, file: File) {
        putNextEntry(ZipEntry(name))
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered().use { input ->
                java.security.DigestInputStream(input, digest).copyTo(this)
            }
            check(mediaEntryName(digest.digest().hex()) == name) { "Media hash mismatch" }
        } finally {
            closeEntry()
        }
    }

    private val mediaDirectory: File
        get() = File(context.filesDir, "memes")

    private companion object {
        const val AUTOMATIC_BACKUP_FILE_NAME = "meme-organizer-library-backup.zip"
        const val AUTOMATIC_BACKUP_TEMP_FILE_NAME = ".meme-organizer-library-backup.new.zip"
        const val LEGACY_AUTOMATIC_BACKUP_PREVIOUS_FILE_NAME =
            ".meme-organizer-library-backup.previous.zip"
    }
}

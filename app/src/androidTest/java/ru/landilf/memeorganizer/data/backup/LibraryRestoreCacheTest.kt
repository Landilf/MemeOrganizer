package ru.landilf.memeorganizer.data.backup

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ru.landilf.memeorganizer.data.storage.database.AppDatabase
import ru.landilf.memeorganizer.data.storage.entities.album.AlbumEntity
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeTagEntity
import ru.landilf.memeorganizer.data.storage.entities.meme.TagEntity
import ru.landilf.memeorganizer.data.storage.mappers.meme.MemeStorageMapper
import ru.landilf.memeorganizer.data.storage.repository.MemeRepositoryImpl
import ru.landilf.memeorganizer.domain.model.importing.ImportResult
import ru.landilf.memeorganizer.domain.model.importing.ImportSource
import ru.landilf.memeorganizer.domain.model.settings.DEFAULT_BACKUP_LOCATION
import ru.landilf.memeorganizer.domain.repository.MemeThumbnailRepository
import ru.landilf.memeorganizer.fixtures.imageEntity
import ru.landilf.memeorganizer.fixtures.sha256Hex
import ru.landilf.memeorganizer.fixtures.testDatabase

class LibraryRestoreCacheTest {
    private lateinit var root: File
    private lateinit var database: AppDatabase
    private lateinit var context: Context
    private var scheduled = 0

    @Before
    fun setUp() {
        val application = ApplicationProvider.getApplicationContext<Context>()
        root =
            File(application.cacheDir, "backup-cache-test-${UUID.randomUUID()}").apply { mkdirs() }
        context =
            object : ContextWrapper(application) {
                override fun getSharedPreferences(name: String, mode: Int) =
                    application.getSharedPreferences("${root.name}-$name", mode)

                override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }

                override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
            }
        database = testDatabase(application)
    }

    @After
    fun tearDown() {
        database.close()
        for (name in listOf("published_backup", "backup_revision")) {
            context.deleteSharedPreferences("${root.name}-$name")
        }
        root.deleteRecursively()
    }

    private fun backupRepository(
        storage: Context = context,
        afterRestore: () -> Unit = {},
    ): LibraryBackupRepositoryImpl {
        val thumbnailRepository =
            object : MemeThumbnailRepository {
                override suspend fun scheduleMissing() = Unit

                override suspend fun scheduleAfterRestore() {
                    scheduled++
                    afterRestore()
                }

                override suspend fun delete(storedFileName: String) = Unit
            }
        return LibraryBackupRepositoryImpl(
            storage,
            database,
            database.memeDao(),
            database.tagDao(),
            database.albumDao(),
            thumbnailRepository,
        )
    }

    private fun treeBackup(): TreeBackup {
        val folder = File(root, "external").apply { mkdirs() }
        return TreeBackup(
            context,
            Uri.fromFile(folder),
            context.getSharedPreferences("published_backup", Context.MODE_PRIVATE),
            DocumentFile.fromFile(folder),
        )
    }

    @Test
    fun retryRemovesOnlyTheInterruptedEmptyDocument() {
        val store = treeBackup()
        val folder = File(root, "external")
        store.publish { it.write(1) }
        val previous = folder.listFiles()!!.single()
        val unrelated =
            File(folder, "MemeOrganizer-${UUID.randomUUID()}.zip").apply { createNewFile() }

        // Skip the normal Exception cleanup to simulate losing the writer process.
        assertThrows(AssertionError::class.java) {
            store.publish { throw AssertionError("Process stopped") }
        }
        val interrupted = folder.listFiles()!!.single { it != previous && it != unrelated }
        assertEquals(0L, interrupted.length())
        val retry = treeBackup()
        retry.publish(keep = 2) { it.write(2) }

        assertTrue(retry.exists(verify = true))
        assertTrue(!interrupted.exists())
        assertTrue(unrelated.exists())
        assertEquals(1, previous.readBytes().single().toInt())
    }

    @Test
    fun retryPreservesAnInterruptedDocumentWithExternalContent() {
        val store = treeBackup()
        assertThrows(AssertionError::class.java) {
            store.publish { throw AssertionError("Process stopped") }
        }
        val interrupted = File(root, "external").listFiles()!!.single()
        interrupted.writeText("external")
        treeBackup().publish { it.write(2) }
        assertEquals("external", interrupted.readText())
    }

    @Test
    fun onlyReplacesVerifiedDocumentsOwnedByThisInstallation() {
        val store = treeBackup()
        val folder = File(root, "external")
        val legacy = File(folder, "meme-organizer-library-backup.zip").apply { writeText("legacy") }
        store.publish { it.write(1) }
        val first = folder.listFiles()!!.single { it != legacy }
        assertTrue(
            first.name.startsWith("meme-organizer-library-backup-auto-") && first.extension == "zip"
        )
        assertThrows(java.io.IOException::class.java) {
            store.publish {
                it.write(2)
                throw java.io.IOException("Interrupted")
            }
        }
        assertTrue(store.exists())
        assertEquals(1, first.readBytes().single().toInt())
        store.publish { it.write(3) }
        assertTrue(!first.exists())
        assertEquals("legacy", legacy.readText())
        assertEquals(2, folder.listFiles()!!.size)
    }

    @Test
    fun revisionAndArchiveAdvanceTogetherAcrossFailedWrites() {
        val store = treeBackup()
        val key = ":" + Uri.fromFile(File(root, "external"))
        val state = context.getSharedPreferences("published_backup", Context.MODE_PRIVATE)
        store.publish(revision = "first") { it.write(1) }
        val first = state.getString("uri$key", null)
        assertThrows(java.io.IOException::class.java) {
            store.publish(revision = "second") {
                throw java.io.IOException("No space left on device")
            }
        }
        assertEquals(first, state.getString("uri$key", null))
        assertEquals("first", state.getString("revision$key", null))
        assertTrue(treeBackup().exists(verify = true))
        treeBackup().publish(revision = "second") { it.write(2) }
        assertNotEquals(first, state.getString("uri$key", null))
        assertEquals("second", state.getString("revision$key", null))
    }

    @Test
    fun restoreUsesNewCacheKeysAndSchedulesThumbnails() = runBlocking {
        val bytes = "original media".toByteArray()
        val hash = bytes.sha256Hex()
        val oldName = UUID.randomUUID().toString()
        val media = File(context.filesDir, "memes").apply { mkdirs() }
        File(media, oldName).writeBytes(bytes)
        database
            .memeDao()
            .insert(
                imageEntity(fileName = "meme.png", contentHash = hash, storedFileName = oldName)
            )
        val repository = backupRepository()
        val archive = File(root, "backup.zip")
        repository.create(Uri.fromFile(archive))
        val staleThumbnail = File(context.filesDir, "thumbnails/$oldName.webp")
        staleThumbnail.parentFile!!.mkdirs()
        staleThumbnail.writeText("stale")

        val store = treeBackup()
        store.publish { it.write(1) }
        val previous = File(root, "external").listFiles()!!.single()
        repository.restore(Uri.fromFile(archive), merge = false)
        assertTrue(!store.exists())
        store.publish { it.write(2) }
        assertEquals(1, previous.readBytes().single().toInt())

        val restored = database.memeDao().getAll().single()
        assertNotEquals(oldName, restored.storedFileName)
        assertEquals(hash, restored.contentHash)
        assertTrue(
            File(context.filesDir, "memes/${restored.storedFileName}")
                .readBytes()
                .contentEquals(bytes)
        )
        assertTrue(!File(context.filesDir, "thumbnails/${restored.storedFileName}.webp").exists())
        assertEquals(1, scheduled)
    }

    @Test
    fun mergeSkipsActiveAndTrashedDuplicatesAndPreservesEdits() = runBlocking {
        val repo = backupRepository()
        val media = File(context.filesDir, "memes").apply { mkdirs() }
        val dao = database.memeDao()
        suspend fun add(name: String): Long {
            val bytes = name.toByteArray()
            File(media, name).writeBytes(bytes)
            return dao.insert(
                imageEntity(
                    fileName = "$name.png",
                    contentHash = bytes.sha256Hex(),
                    storedFileName = name,
                )
            )
        }
        val existing = add("existing")
        val removed = add("removed")
        val missing = add("missing")
        val uri = Uri.fromFile(File(root, "merge.zip"))
        repo.create(uri)
        dao.updateDescription(existing, "edited")
        dao.moveToTrash(removed, 123L)
        dao.deleteById(missing)
        File(media, "missing").delete()
        add("local")
        val preview = repo.preview(uri)
        assertEquals(1, preview.missing)
        assertEquals(1, repo.restore(uri, preview = preview).memeCount)
        assertEquals(0, repo.restore(uri).memeCount)
        assertEquals("edited", dao.getById(existing)?.description)
        assertEquals(123L, dao.trashed(removed)?.trashedAtMillis)
        assertEquals(3, dao.getAll().size)
        assertEquals(4, media.listFiles()!!.size)
    }

    private suspend fun seedMedia(): Long {
        val media = File(context.filesDir, "memes").apply { mkdirs() }
        val bytes = "fixture".toByteArray()
        File(media, "fixture").writeBytes(bytes)
        val row =
            imageEntity("example.png", bytes.sha256Hex(), "fixture", 123L, "Кот")
                .copy(isFavorite = true, lastUsedAtMillis = 456L, usageCount = 8L)
        return database.memeDao().insert(row)
    }

    @Test
    fun mergeIntoEmptyLibraryRestoresMetadataAndRelationships() = runBlocking {
        val id = seedMedia()
        val dao = database.memeDao()
        val original = dao.getAll().single()
        val tags = database.tagDao()
        val tag = tags.insertTag(TagEntity(name = "Cat", normalizedName = "cat"))
        tags.insertLink(MemeTagEntity(id, tag))
        val albums = database.albumDao()
        val album = AlbumEntity(name = "Cats", normalizedName = "cats", createdAtMillis = 321L)
        albums.insertWithMemes(album, setOf(id))
        val repo = backupRepository()
        val uri = Uri.fromFile(File(root, "export.zip"))
        repo.create(uri)
        albums.deleteAll()
        tags.deleteAll()
        dao.deleteAll()
        assertTrue(File(context.filesDir, "memes/fixture").delete())

        assertEquals(1, repo.restore(uri).memeCount)
        val restored = dao.getAll().single()
        assertEquals(
            original.copy(id = restored.id, storedFileName = restored.storedFileName),
            restored,
        )
        assertEquals(
            "fixture",
            File(context.filesDir, "memes/" + restored.storedFileName).readText(),
        )
        assertEquals(listOf("Cat"), tags.getMemeTags(restored.id))
        val link = albums.getAllMemeLinks().single()
        assertEquals(restored.id, link.memeId)
        assertEquals(album.copy(id = link.albumId), albums.getAll().single())
    }

    @Test
    fun mergeRepairsMissingAndCorruptMediaWithoutChangingLocalState() = runBlocking {
        val active = seedMedia()
        val media = File(context.filesDir, "memes")
        val dao = database.memeDao()
        val second = File(media, "second").apply { writeText("second") }
        val removed =
            dao.insert(imageEntity("second.png", second.readBytes().sha256Hex(), second.name))
        val repo = backupRepository()
        val archive = File(root, "good.zip")
        val uri = Uri.fromFile(archive)
        repo.create(uri)
        val digest = archive.readBytes().sha256Hex()

        dao.updateDescription(active, "local edit")
        dao.moveToTrash(removed, 123L)
        val albums = database.albumDao()
        albums.insertWithMemes(
            AlbumEntity(name = "Local", normalizedName = "local", createdAtMillis = 1),
            setOf(active),
        )
        val tags = database.tagDao()
        val tag = tags.insertTag(TagEntity(name = "Local", normalizedName = "local"))
        tags.insertLink(MemeTagEntity(active, tag))
        val before = dao.includingTrash()
        val links = albums.allLinksIncludingTrash()
        assertTrue(File(media, "fixture").delete())
        second.writeText("broken")

        val preview = repo.preview(uri)
        assertEquals(0, preview.missing)
        assertEquals(2, preview.repairable)
        val result = repo.restore(uri, preview = preview)
        assertEquals(0, result.memeCount)
        assertEquals(2, result.repaired)
        val after = dao.includingTrash()
        assertEquals(before.size, after.size)
        for ((old, row) in before.zip(after)) {
            assertEquals(old.copy(storedFileName = row.storedFileName), row)
            assertNotEquals(old.storedFileName, row.storedFileName)
            assertEquals(row.contentHash, File(media, row.storedFileName).readBytes().sha256Hex())
        }
        assertEquals(links, albums.allLinksIncludingTrash())
        assertEquals(listOf("Local"), tags.getMemeTags(active))
        assertEquals(
            "broken",
            File(context.filesDir, "damaged-media").listFiles()!!.single().readText(),
        )
        assertEquals(0, repo.preview(uri).repairable)
        assertEquals(0, repo.restore(uri).repaired)
        assertEquals(after, dao.includingTrash())
        assertEquals(2, media.listFiles()!!.size)
        assertEquals(digest, archive.readBytes().sha256Hex())
    }

    @Test
    fun failedRepairRollsBackNewNamesAndRetainsDamagedBytes() = runBlocking {
        val id = seedMedia()
        val repo = backupRepository()
        val uri = Uri.fromFile(File(root, "repair.zip"))
        repo.create(uri)
        val media = File(context.filesDir, "memes")
        val damaged = File(media, "fixture").apply { writeText("invalid") }
        val sql = database.openHelper.writableDatabase
        sql.execSQL(
            "CREATE TRIGGER reject_repair BEFORE UPDATE OF storedFileName ON memes " +
                "BEGIN SELECT RAISE(ABORT, 'blocked repair'); END"
        )
        try {
            val error = runCatching { repo.restore(uri) }.exceptionOrNull()
            assertTrue(error.toString(), error?.message?.contains("blocked repair") == true)
        } finally {
            sql.execSQL("DROP TRIGGER reject_repair")
        }
        assertEquals("fixture", database.memeDao().getById(id)?.storedFileName)
        assertEquals(damaged, media.listFiles()!!.single())
        assertEquals("invalid", damaged.readText())
        assertTrue(!File(context.filesDir, ".pending-merge").exists())
        assertEquals(1, repo.restore(uri).repaired)
    }

    @Test
    fun interruptedMergeRemovesOnlyUncommittedFiles() = runBlocking {
        seedMedia()
        val media = File(context.filesDir, "memes")
        val candidate = File(root, "stage").apply { mkdirs() }
        val recovery = LibraryMergeRecovery(context.filesDir)
        for (name in listOf("new", "reused")) File(candidate, name).writeText(name)
        recovery.publish(
            candidate,
            listOf(
                LibraryMergeRecovery.Move("new", "new".toByteArray().sha256Hex(), "fixture"),
                LibraryMergeRecovery.Move("reused", "reused".toByteArray().sha256Hex()),
            ),
        )
        val unrelated = File(media, "reused")
        assertTrue(unrelated.delete())
        unrelated.writeText("external")

        val sql = database.openHelper.writableDatabase
        repeat(2) { LibraryMergeRecovery(context.filesDir).recover(sql) }
        assertEquals(setOf("fixture", "reused"), media.list()!!.toSet())
        assertEquals("external", unrelated.readText())
        assertEquals("fixture", File(media, "fixture").readText())
        assertTrue(!File(context.filesDir, ".pending-merge").exists())
    }

    @Test
    fun failedQuarantineKeepsCommittedRepairAndRetriesCleanup() = runBlocking {
        val id = seedMedia()
        val repo = backupRepository()
        val uri = Uri.fromFile(File(root, "repair.zip"))
        repo.create(uri)
        val media = File(context.filesDir, "memes")
        val old = File(media, "fixture").apply { writeText("invalid") }
        val blocked = File(context.filesDir, "damaged-media").apply { writeText("occupied") }
        val journal = File(context.filesDir, ".pending-merge")

        assertEquals(1, repo.restore(uri).repaired)
        val pending = journal.readText()
        val sql = database.openHelper.writableDatabase
        LibraryMergeRecovery(context.filesDir).tryCleanup(sql)
        val repaired = database.memeDao().includingTrash().single()
        assertEquals(id, repaired.id)
        assertEquals("fixture", File(media, repaired.storedFileName).readText())
        assertEquals("invalid", old.readText())
        assertEquals("occupied", blocked.readText())
        assertTrue(runCatching { repo.restore(uri) }.isFailure)
        assertEquals(pending, journal.readText())

        assertTrue(blocked.delete())
        LibraryMergeRecovery(context.filesDir).tryCleanup(sql)
        assertTrue(!journal.exists())
        assertTrue(!old.exists())
        assertEquals("invalid", File(blocked, repaired.storedFileName).readText())
        assertEquals(0, repo.restore(uri).repaired)
    }

    @Test
    fun malformedMergeJournalSurvivesStartupAndBlocksNewRestore() = runBlocking {
        seedMedia()
        val repo = backupRepository()
        val uri = Uri.fromFile(File(root, "library.zip"))
        repo.create(uri)
        val journal = File(context.filesDir, ".pending-merge").apply { writeText("[") }
        LibraryMergeRecovery(context.filesDir).tryCleanup(database.openHelper.writableDatabase)
        assertTrue(runCatching { repo.restore(uri) }.exceptionOrNull() is org.json.JSONException)
        assertEquals("[", journal.readText())
        assertEquals("fixture", File(context.filesDir, "memes/fixture").readText())
    }

    @Test
    fun committedMergeKeepsNewFilesAndQuarantinesOldBytesAfterRestart() = runBlocking {
        val id = seedMedia()
        val media = File(context.filesDir, "memes")
        File(media, "fixture").writeText("invalid")
        val candidate = File(root, "stage").apply { mkdirs() }
        File(candidate, "new").writeText("fixture")
        val recovery = LibraryMergeRecovery(context.filesDir)
        recovery.publish(
            candidate,
            listOf(LibraryMergeRecovery.Move("new", "fixture".toByteArray().sha256Hex(), "fixture")),
        )
        assertEquals(1, database.memeDao().replaceMediaFile(id, "fixture", "new"))
        val sql = database.openHelper.writableDatabase
        repeat(2) { LibraryMergeRecovery(context.filesDir).recover(sql) }
        assertEquals("new", media.list()!!.single())
        assertEquals("fixture", File(media, "new").readText())
        assertEquals("invalid", File(context.filesDir, "damaged-media/new").readText())
        assertTrue(!File(context.filesDir, ".pending-merge").exists())
    }

    @Test
    fun importDuringDirectorySwapSurvivesReplacement() = runBlocking {
        seedMedia()
        val dao = database.memeDao()
        val imports = MemeRepositoryImpl(context, dao, MemeStorageMapper())
        val source = File(root, "shared.png").apply { writeText("incoming") }
        val uri = Uri.fromFile(File(root, "swap.zip"))
        lateinit var pending: Deferred<ImportResult>
        val storage =
            object : ContextWrapper(context) {
                override fun getFilesDir(): File {
                    val dir = super.getFilesDir()
                    // Start the real import after moving the old directory, before activating the
                    // new one.
                    if (
                        File(dir, ".memes-before-restore").exists() && !File(dir, "memes").exists()
                    ) {
                        check(libraryFiles.isLocked)
                        pending =
                            async(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
                                imports.importMeme(ImportSource(Uri.fromFile(source).toString()))
                            }
                        check(!pending.isCompleted)
                    }
                    return dir
                }
            }
        val repo = backupRepository(storage)
        repo.create(uri)
        repo.restore(uri, merge = false, preview = repo.preview(uri))
        assertTrue(pending.await() is ImportResult.Imported)
        val rows = dao.getAll()
        assertEquals(2, rows.size)
        assertEquals(
            setOf("fixture".toByteArray().sha256Hex(), source.readBytes().sha256Hex()),
            rows.map { it.contentHash }.toSet(),
        )
        for (row in rows) {
            val file = File(context.filesDir, "memes/" + row.storedFileName)
            assertEquals(row.contentHash, file.readBytes().sha256Hex())
        }
    }

    @Test
    fun failedInsertAfterSwapRollsBackFilesAndDatabase() = runBlocking {
        val id = seedMedia()
        val repo = backupRepository()
        val dao = database.memeDao()
        val archive = File(root, "rollback.zip")
        val uri = Uri.fromFile(archive)
        repo.create(uri)
        val hash = archive.readBytes().sha256Hex()
        dao.updateDescription(id, "local edit")
        val before = dao.includingTrash()
        val sql = database.openHelper.writableDatabase
        sql.execSQL(
            "CREATE TRIGGER reject_restore BEFORE INSERT ON memes " +
                "BEGIN SELECT RAISE(ABORT, 'blocked restore insert'); END"
        )
        try {
            val error = runCatching { repo.restore(uri, merge = false) }.exceptionOrNull()
            assertTrue(error.toString(), error?.message?.contains("blocked restore insert") == true)
        } finally {
            sql.execSQL("DROP TRIGGER reject_restore")
        }
        assertEquals(before, dao.includingTrash())
        val media = File(context.filesDir, "memes")
        assertEquals("fixture", media.listFiles()!!.single().name)
        assertEquals(before.single().contentHash, File(media, "fixture").readBytes().sha256Hex())
        assertEquals(hash, archive.readBytes().sha256Hex())
        assertEquals(0, scheduled)
        assertEquals(1, repo.restore(uri, merge = false).memeCount)
        assertEquals("Кот", dao.getAll().single().description)
    }

    @Test
    fun changedArchiveAfterPreviewIsRejectedBeforeMergeOrReplacement() = runBlocking {
        val id = seedMedia()
        val repo = backupRepository()
        val uri = Uri.fromFile(File(root, "preview.zip"))
        repo.create(uri)
        val preview = repo.preview(uri)

        val dao = database.memeDao()
        dao.updateDescription(id, "different archive")
        repo.create(uri)
        dao.updateDescription(id, "Кот")
        val current = repo.preview(uri)
        assertEquals(preview.currentRevision, current.currentRevision)
        assertNotEquals(preview.archiveRevision, current.archiveRevision)

        for (merge in listOf(true, false)) {
            val error = runCatching { repo.restore(uri, merge, preview) }.exceptionOrNull()
            assertTrue(error is IllegalArgumentException)
            assertEquals("Кот", dao.getById(id)?.description)
            assertEquals("fixture", File(context.filesDir, "memes/fixture").readText())
            assertTrue(repo.safetyCopy() == null)
            assertEquals(0, scheduled)
        }
    }

    @Test
    fun replacementRefusesLibraryChangedAfterPreview() = runBlocking {
        val id = seedMedia()
        val repo = backupRepository()
        val uri = Uri.fromFile(File(root, "replace.zip"))
        repo.create(uri)
        val preview = repo.preview(uri)
        database.memeDao().updateDescription(id, "edited")
        val error =
            runCatching { repo.restore(uri, merge = false, preview = preview) }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertEquals("edited", database.memeDao().getById(id)?.description)
        assertEquals("fixture", File(context.filesDir, "memes/fixture").readText())
        assertEquals(0, scheduled)
    }

    @Test
    @androidx.test.filters.SdkSuppress(minSdkVersion = 29)
    fun revertingEditWhilePublishingStillRequestsFollowUp() = runBlocking {
        val id = seedMedia()
        val repo = backupRepository()
        val directory = DEFAULT_BACKUP_LOCATION.toUri()
        val state = context.getSharedPreferences("published_backup", Context.MODE_PRIVATE)
        try {
            repo.saveArchive(directory, onlyChanged = true)
            assertTrue(!repo.needsBackup(directory))
            database.memeDao().updateDescription(id, "temporary")
            lateinit var requested: Deferred<Boolean>
            repo.saveArchive(directory, onlyChanged = true) {
                database.memeDao().updateDescription(id, "Кот")
                requested =
                    async(start = CoroutineStart.UNDISPATCHED) { repo.needsBackup(directory) }
            }
            assertTrue(repo.needsBackup(directory))
            assertTrue("The change observer missed the reverted edit", requested.await())
            assertEquals(1, repo.saveArchive(directory, onlyChanged = true)?.memeCount)
            assertTrue(!backupRepository().needsBackup(directory))
            val current = requireNotNull(state.getString("uri", null)).toUri()
            val preview = repo.preview(current)
            assertTrue(preview.currentRevision.startsWith(preview.archiveRevision))
        } finally {
            state.getString("uri", null)?.let {
                context.contentResolver.delete(it.toUri(), null, null)
            }
        }
        Unit
    }

    @Test
    fun corruptArchiveDoesNotReplaceExistingLibrary() = runBlocking {
        val oldBytes = "existing media".toByteArray()
        val oldHash = oldBytes.sha256Hex()
        val media = File(context.filesDir, "memes").apply { mkdirs() }
        File(media, "existing").writeBytes(oldBytes)
        val old =
            imageEntity(
                fileName = "existing.png",
                contentHash = oldHash,
                storedFileName = "existing",
            )
        database.memeDao().insert(old)
        val repository = backupRepository()
        val candidateHash = "expected".toByteArray().sha256Hex()
        val manifest =
            LibraryBackupSnapshot(
                    listOf(
                        BackupMeme(
                            candidateHash,
                            "new.png",
                            "Image",
                            "image/png",
                            2,
                            "",
                            emptyList(),
                            false,
                            null,
                            0,
                            "new",
                        )
                    ),
                    emptyList(),
                )
                .toJson()
                .toString()
        val archive = File(root, "corrupt.zip")
        ZipOutputStream(archive.outputStream()).use { zip ->
            for ((name, content) in
                listOf("manifest.json" to manifest, "media/$candidateHash" to "corrupted")) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }

        assertThrows(IllegalStateException::class.java) {
            runBlocking { repository.restore(Uri.fromFile(archive), merge = false) }
        }

        val remaining = database.memeDao().getAll().single()
        assertEquals(oldHash, remaining.contentHash)
        assertEquals("existing", remaining.storedFileName)
        assertTrue(File(media, "existing").readBytes().contentEquals(oldBytes))
        assertEquals(0, scheduled)
    }

    @Test
    fun thumbnailSchedulingFailureDoesNotRollBackCompletedRestore() = runBlocking {
        val bytes = "media".toByteArray()
        val hash = bytes.sha256Hex()
        val media = File(context.filesDir, "memes").apply { mkdirs() }
        File(media, "original").writeBytes(bytes)
        database
            .memeDao()
            .insert(
                imageEntity(fileName = "meme.png", contentHash = hash, storedFileName = "original")
            )
        val repository = backupRepository { error("scheduler unavailable") }
        val archive = File(root, "backup.zip")
        repository.create(Uri.fromFile(archive))

        val result = repository.restore(Uri.fromFile(archive), merge = false)

        assertEquals(1, result.memeCount)
        assertEquals(1, scheduled)
        val restored = database.memeDao().getAll().single()
        assertEquals(hash, restored.contentHash)
        assertNotEquals("original", restored.storedFileName)
        assertTrue(File(media, restored.storedFileName).readBytes().contentEquals(bytes))
    }
}

package ru.landilf.memeorganizer.data.backup

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ru.landilf.memeorganizer.data.storage.database.AppDatabase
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

    private fun backupRepository(afterRestore: () -> Unit = {}): LibraryBackupRepositoryImpl {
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
            context,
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
            context, Uri.fromFile(folder),
            context.getSharedPreferences("published_backup", Context.MODE_PRIVATE),
            DocumentFile.fromFile(folder),
        )
    }

    @Test
    fun onlyReplacesVerifiedDocumentsOwnedByThisInstallation() {
        val store = treeBackup()
        val folder = File(root, "external")
        val legacy = File(folder, "meme-organizer-library-backup.zip").apply { writeText("legacy") }
        store.publish { it.write(1) }
        val first = folder.listFiles()!!.single { it != legacy }
        assertThrows(java.io.IOException::class.java) {
            store.publish { it.write(2); throw java.io.IOException("Interrupted") }
        }
        assertTrue(store.exists())
        assertEquals(1, first.readBytes().single().toInt())
        store.publish { it.write(3) }
        assertTrue(!first.exists())
        assertEquals("legacy", legacy.readText())
        assertEquals(2, folder.listFiles()!!.size)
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
                imageEntity(
                    fileName = "meme.png",
                    contentHash = hash,
                    storedFileName = oldName,
                )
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
            return dao.insert(imageEntity(fileName = "$name.png", contentHash = bytes.sha256Hex(), storedFileName = name))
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
                imageEntity(
                    fileName = "meme.png",
                    contentHash = hash,
                    storedFileName = "original",
                )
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

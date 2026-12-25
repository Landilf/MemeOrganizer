package ru.landilf.memeorganizer.data.backup

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.security.MessageDigest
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
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeEntity
import ru.landilf.memeorganizer.domain.repository.MemeThumbnailRepository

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
                override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }

                override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
            }
        database = Room.inMemoryDatabaseBuilder(application, AppDatabase::class.java).build()
    }

    @After
    fun tearDown() {
        database.close()
        root.deleteRecursively()
    }

    @Test
    fun restoreUsesNewCacheKeysAndSchedulesThumbnails() = runBlocking {
        val bytes = "original media".toByteArray()
        val hash =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
                "%02x".format(it)
            }
        val oldName = UUID.randomUUID().toString()
        val media = File(context.filesDir, "memes").apply { mkdirs() }
        File(media, oldName).writeBytes(bytes)
        database
            .memeDao()
            .insert(
                MemeEntity(
                    fileName = "meme.png",
                    mediaType = "Image",
                    mimeType = "image/png",
                    addedAtMillis = 1,
                    contentHash = hash,
                    storedFileName = oldName,
                )
            )
        val thumbnailRepository =
            object : MemeThumbnailRepository {
                override suspend fun scheduleMissing() = Unit

                override suspend fun scheduleAfterRestore() {
                    scheduled++
                }

                override suspend fun delete(storedFileName: String) = Unit
            }
        val repository =
            LibraryBackupRepositoryImpl(
                context,
                database,
                database.memeDao(),
                database.tagDao(),
                database.albumDao(),
                thumbnailRepository,
            )
        val archive = File(root, "backup.zip")
        repository.create(Uri.fromFile(archive))
        val staleThumbnail = File(context.filesDir, "thumbnails/$oldName.webp")
        staleThumbnail.parentFile!!.mkdirs()
        staleThumbnail.writeText("stale")

        repository.restore(Uri.fromFile(archive))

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
    fun corruptArchiveDoesNotReplaceExistingLibrary() = runBlocking {
        val oldBytes = "existing media".toByteArray()
        val oldHash =
            MessageDigest.getInstance("SHA-256").digest(oldBytes).joinToString("") {
                "%02x".format(it)
            }
        val media = File(context.filesDir, "memes").apply { mkdirs() }
        File(media, "existing").writeBytes(oldBytes)
        val old =
            MemeEntity(
                fileName = "existing.png",
                mediaType = "Image",
                mimeType = "image/png",
                addedAtMillis = 1,
                contentHash = oldHash,
                storedFileName = "existing",
            )
        database.memeDao().insert(old)
        val thumbnails =
            object : MemeThumbnailRepository {
                override suspend fun scheduleMissing() = Unit

                override suspend fun scheduleAfterRestore() {
                    scheduled++
                }

                override suspend fun delete(storedFileName: String) = Unit
            }
        val repository =
            LibraryBackupRepositoryImpl(
                context,
                database,
                database.memeDao(),
                database.tagDao(),
                database.albumDao(),
                thumbnails,
            )
        val candidateHash =
            MessageDigest.getInstance("SHA-256").digest("expected".toByteArray()).joinToString("") {
                "%02x".format(it)
            }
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
            runBlocking { repository.restore(Uri.fromFile(archive)) }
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
        val hash =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
                "%02x".format(it)
            }
        val media = File(context.filesDir, "memes").apply { mkdirs() }
        File(media, "original").writeBytes(bytes)
        database
            .memeDao()
            .insert(
                MemeEntity(
                    fileName = "meme.png",
                    mediaType = "Image",
                    mimeType = "image/png",
                    addedAtMillis = 1,
                    contentHash = hash,
                    storedFileName = "original",
                )
            )
        val thumbnails =
            object : MemeThumbnailRepository {
                override suspend fun scheduleMissing() = Unit

                override suspend fun scheduleAfterRestore() {
                    scheduled++
                    error("scheduler unavailable")
                }

                override suspend fun delete(storedFileName: String) = Unit
            }
        val repository =
            LibraryBackupRepositoryImpl(
                context,
                database,
                database.memeDao(),
                database.tagDao(),
                database.albumDao(),
                thumbnails,
            )
        val archive = File(root, "backup.zip")
        repository.create(Uri.fromFile(archive))

        val result = repository.restore(Uri.fromFile(archive))

        assertEquals(1, result.memeCount)
        assertEquals(1, scheduled)
        val restored = database.memeDao().getAll().single()
        assertEquals(hash, restored.contentHash)
        assertNotEquals("original", restored.storedFileName)
        assertTrue(File(media, restored.storedFileName).readBytes().contentEquals(bytes))
    }
}

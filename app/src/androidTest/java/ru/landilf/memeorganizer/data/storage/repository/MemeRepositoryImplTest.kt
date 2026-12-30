package ru.landilf.memeorganizer.data.storage.repository

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import ru.landilf.memeorganizer.core.storage.mediaContentUri
import ru.landilf.memeorganizer.data.media.DeviceMedia
import ru.landilf.memeorganizer.data.media.OriginalRemoval
import ru.landilf.memeorganizer.data.storage.database.AppDatabase
import ru.landilf.memeorganizer.data.storage.mappers.meme.MemeStorageMapper
import ru.landilf.memeorganizer.domain.model.importing.ImportResult
import ru.landilf.memeorganizer.domain.model.importing.ImportSource
import ru.landilf.memeorganizer.domain.model.importing.Original
import ru.landilf.memeorganizer.fixtures.testDatabase

@RunWith(AndroidJUnit4::class)
class MemeRepositoryImplTest {
    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: MemeRepositoryImpl
    private lateinit var sourceFile: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = testDatabase(context)
        repository = MemeRepositoryImpl(context, database.memeDao(), MemeStorageMapper())
        sourceFile = File.createTempFile("meme-test-", ".png", context.cacheDir)
        sourceFile.writeBytes(byteArrayOf(1, 2, 3, 4))
    }

    @After
    fun tearDown() {
        runBlocking {
            database
                .memeDao()
                .observeMemes()
                .first()
                .map { it.meme }
                .forEach { File(context.filesDir, "memes/${it.storedFileName}").delete() }
        }
        database.close()
        sourceFile.delete()
    }

    @Test
    fun importsFileAndDetectsDuplicate() = runBlocking {
        val source = ImportSource(Uri.fromFile(sourceFile).toString())

        val first = repository.importMeme(source)
        val second = repository.importMeme(source)

        assertTrue(first is ImportResult.Imported)
        assertTrue(second is ImportResult.Duplicate)
        val stored = database.memeDao().observeMemes().first().map { it.meme }
        assertEquals(1, stored.size)
        assertTrue((first as ImportResult.Imported).meme.id > 0)
        assertEquals(stored.single().id, first.meme.id)
        assertEquals(stored.single().storedFileName, first.meme.storedFileName)
        assertTrue(
            File(context.filesDir, "memes/${stored.single().storedFileName}")
                .readBytes()
                .contentEquals(sourceFile.readBytes())
        )
        assertEquals(stored.single().id, (second as ImportResult.Duplicate).existingMeme.id)
    }

    @Test
    fun duplicateInTrashIsReportedAndNotSilentlyReimported() = runBlocking {
        val source = ImportSource(Uri.fromFile(sourceFile).toString())
        val first = repository.importMeme(source) as ImportResult.Imported
        val dao = database.memeDao()
        dao.moveToTrash(first.meme.id, 100)
        try {
            val result = repository.importMeme(source) as ImportResult.Duplicate
            assertTrue(result.inTrash)
            assertTrue(dao.getAll().isEmpty())
            assertEquals(first.meme.id, dao.observeTrash().first().single().id)
        } finally {
            dao.restore(listOf(first.meme.id))
        }
    }

    @Test
    fun removalRequiresUnchangedSourceAndIntactActiveCopy() = runBlocking {
        val source = ImportSource(Uri.fromFile(sourceFile).toString())
        val first = repository.importMeme(source) as ImportResult.Imported
        val copy = File(context.filesDir, "memes/${first.meme.storedFileName}")
        val external = File.createTempFile("test", ".png", copy.parentFile)
        val dao = database.memeDao()
        try {
            external.writeBytes(sourceFile.readBytes())
            val uri = mediaContentUri(context, external, "test.png", "image/png")
            val original = Original(uri.toString(), first.meme.contentHash)
            val media = DeviceMedia(context, dao)
            assertEquals(uri, media.verified(original))
            // A matching URI from an unrelated FileProvider is still not a deletion target.
            val result =
                OriginalRemoval(context, media).remove(listOf(original)) {
                    error("Unexpected request")
                }
            assertTrue(result.isEmpty())
            assertTrue(external.exists())
            external.writeBytes(byteArrayOf(4, 3, 2, 1))
            assertEquals(null, media.verified(original))
            external.writeBytes(sourceFile.readBytes())
            dao.moveToTrash(first.meme.id, 100)
            assertEquals(null, media.verified(original))
            dao.restore(listOf(first.meme.id))
            copy.writeBytes(byteArrayOf(4, 3, 2, 1))
            assertEquals(null, media.verified(original))
        } finally {
            external.delete()
            dao.restore(listOf(first.meme.id))
        }
    }

    @Test
    fun concurrentImportsCreateOnlyOneRecord() = runBlocking {
        val source = ImportSource(Uri.fromFile(sourceFile).toString())

        val results = List(2) { async { repository.importMeme(source) } }.awaitAll()

        assertEquals(1, results.count { it is ImportResult.Imported })
        assertEquals(1, results.count { it is ImportResult.Duplicate })
        assertEquals(1, repository.observeMemes().first().size)
    }
}

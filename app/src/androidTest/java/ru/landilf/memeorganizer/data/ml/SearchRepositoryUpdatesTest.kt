package ru.landilf.memeorganizer.data.ml

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertNotSame
import ru.landilf.memeorganizer.data.storage.repository.SearchTimings
import org.junit.Test
import org.junit.runner.RunWith
import ru.landilf.memeorganizer.core.logging.LightLogStore
import ru.landilf.memeorganizer.data.logging.IndexingEventLogger
import ru.landilf.memeorganizer.data.search.QueryEmbeddingCache
import ru.landilf.memeorganizer.data.storage.database.AppDatabase
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeEntity
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeTagEntity
import ru.landilf.memeorganizer.data.storage.entities.meme.TagEntity
import ru.landilf.memeorganizer.data.storage.entities.search.ExtractedTextChunkEntity
import ru.landilf.memeorganizer.data.storage.entities.search.TextEmbeddingEntity
import ru.landilf.memeorganizer.data.storage.mappers.meme.MemeStorageMapper
import ru.landilf.memeorganizer.data.storage.repository.MemeSearchRepositoryImpl

@RunWith(AndroidJUnit4::class)
class SearchRepositoryUpdatesTest {
    @Test
    fun symbolSearchReadsCurrentDescriptionOcrAndLibrary() = runBlocking {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val directory =
            File(base.cacheDir, "search-updates-${UUID.randomUUID()}").apply { mkdirs() }
        val context =
            object : android.content.ContextWrapper(base) {
                override fun getFilesDir(): File = directory
            }
        val database = Room.inMemoryDatabaseBuilder(base, AppDatabase::class.java).build()
        try {
            val id = UUID.randomUUID().toString()
            val root = File(directory, "models/text/$id").apply { mkdirs() }
            val hash =
                MessageDigest.getInstance("SHA-256").digest("model".toByteArray()).joinToString(
                    ""
                ) {
                    "%02x".format(it)
                }
            File(root, "model.onnx").writeText("model")
            File(root, "tokenizer").mkdirs()
            File(root, "tokenizer/tokenizer.json").writeText("{}")
            File(root, "preset_manifest.json").writeText(modelTestManifest(hash, "model.onnx"))
            File(root, "compatibility.json").writeText(MODEL_TEST_COMPATIBILITY)
            File(root.parentFile, "active").writeText(id)
            val cache = QueryEmbeddingCache(context)
            val installer = LocalModelInstaller(context, cache)
            val log = LightLogStore(context, database.lightLogDao())
            val repository =
                MemeSearchRepositoryImpl(
                    installer,
                    database.memeDao(),
                    database.textEmbeddingDao(),
                    database.extractedTextChunkDao(),
                    MemeStorageMapper(),
                    log,
                    IndexingEventLogger(database.memeDao(), log),
                    cache,
                    database,
                )
            repository.corpusCache.enter()
            val memeId =
                database
                    .memeDao()
                    .insert(
                        MemeEntity(
                            fileName = "cat.png",
                            mediaType = "Image",
                            mimeType = "image/png",
                            addedAtMillis = 1,
                            contentHash = "hash",
                            storedFileName = "cat",
                            description = "hello :)",
                        )
                    )
            database
                .textEmbeddingDao()
                .upsert(TextEmbeddingEntity(memeId, hash, "fingerprint", byteArrayOf(), 1))

            assertEquals(1, repository.search(":)").size)
            val model = requireNotNull(installer.activePackage())
            suspend fun retained() = repository.corpusCache.get(model, SearchTimings(), symbols = true) {
                error("Expected an unchanged corpus")
            }
            val first = retained()
            database.memeDao().markUsed(memeId, 10)
            database.memeDao().updateFavorite(memeId, true)
            assertEquals(true, repository.search(":)").single().meme.isFavorite)
            assertSame(first, retained())
            database.memeDao().updateDescription(memeId, "hello")
            assertEquals(0, repository.search(":)").size)
            database
                .extractedTextChunkDao()
                .insertAll(
                    listOf(
                        ExtractedTextChunkEntity(
                            memeId = memeId,
                            source = "ocr",
                            timestampMs = null,
                            text = ":)",
                            modelReleaseTag = "v0.1.0-mobile",
                            createdAtMillis = 1,
                        )
                    )
                )
            assertEquals(1, repository.search(":)").size)
            database.extractedTextChunkDao().deleteForMemeAndSource(memeId, "ocr")
            assertEquals(0, repository.search(":)").size)
            val tagId = database.tagDao().insertTag(TagEntity(name = ":)", normalizedName = ":)"))
            database.tagDao().insertLink(MemeTagEntity(memeId, tagId))
            assertEquals(1, repository.search(":)").size)
            database.tagDao().clearLinks(memeId)
            assertEquals(0, repository.search(":)").size)
            database.memeDao().updateDescription(memeId, ":)")
            assertEquals(1, repository.search(":)").size)
            database
                .textEmbeddingDao()
                .upsert(TextEmbeddingEntity(memeId, "other-model", "fingerprint", byteArrayOf(), 2))
            assertEquals(0, repository.search(":)").size)
            database
                .textEmbeddingDao()
                .upsert(TextEmbeddingEntity(memeId, hash, "fingerprint", byteArrayOf(), 3))
            assertEquals(1, repository.search(":)").size)
            val beforeExit = retained()
            repository.corpusCache.leave()
            repository.corpusCache.enter()
            assertEquals(1, repository.search(":)").size)
            assertNotSame(beforeExit, retained())
            database.memeDao().updateDescription(memeId, "")
            database.textEmbeddingDao().deleteByMemeId(memeId)
            assertEquals(0, repository.search(")").size)
            database.extractedTextChunkDao().insertAll(
                listOf(ExtractedTextChunkEntity(0, memeId, "ocr", null, ")", model.releaseTag, 5))
            )
            repeat(2) { assertEquals(memeId, repository.search(")").single().meme.id) }
            assertEquals(0, repository.search("))").size)
            database.memeDao().deleteById(memeId)
            assertEquals(0, repository.search(")").size)
            assertEquals(0, repository.search(":)").size)
            repository.corpusCache.leave()
        } finally {
            database.close()
            directory.deleteRecursively()
        }
    }
}

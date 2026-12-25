package ru.landilf.memeorganizer.data.ml

import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import ru.landilf.memeorganizer.data.search.ExpandedSearchQuery
import ru.landilf.memeorganizer.data.search.QueryEmbeddingCache

@RunWith(AndroidJUnit4::class)
class QueryEmbeddingCacheTest {
    private fun withCache(block: (QueryEmbeddingCache, TextModelPackage, Context) -> Unit) {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val prefix = "cache-test-${UUID.randomUUID()}-"
        val context =
            object : android.content.ContextWrapper(base) {
                override fun openOrCreateDatabase(
                    name: String,
                    mode: Int,
                    factory: SQLiteDatabase.CursorFactory?,
                ): SQLiteDatabase = base.openOrCreateDatabase(prefix + name, mode, factory)

                override fun openOrCreateDatabase(
                    name: String,
                    mode: Int,
                    factory: SQLiteDatabase.CursorFactory?,
                    errorHandler: DatabaseErrorHandler?,
                ): SQLiteDatabase =
                    base.openOrCreateDatabase(prefix + name, mode, factory, errorHandler)

                override fun deleteDatabase(name: String): Boolean =
                    base.deleteDatabase(prefix + name)
            }
        val root = File(base.cacheDir, prefix).apply { mkdirs() }
        val cache = QueryEmbeddingCache(context)
        try {
            val hash =
                MessageDigest.getInstance("SHA-256").digest("model".toByteArray()).joinToString(
                    ""
                ) {
                    "%02x".format(it)
                }
            File(root, "model.onnx").writeText("model")
            File(root, "tokenizer").mkdirs()
            File(root, "tokenizer/tokenizer.json").writeText("{}")
            File(root, "preset_manifest.json").writeText(modelTestManifest(hash))
            File(root, "compatibility.json").writeText(MODEL_TEST_COMPATIBILITY)
            block(cache, TextModelPackage.load(root), context)
        } finally {
            cache.close()
            context.deleteDatabase("query_embedding_cache.db")
            root.deleteRecursively()
        }
    }

    @Test
    fun persistsVectorsAndSeparatesQueriesAndExpansionVersions() =
        withCache { cache, model, context ->
            val first = ExpandedSearchQuery("cat", "v1")
            val second = ExpandedSearchQuery("dog", "v1")
            val vector = FloatArray(model.dimension) { it.toFloat() / 100f }
            cache.put(model, first, vector)
            assertNull(cache.get(model, second))
            assertArrayEquals(vector, cache.get(model, first), 0f)
            val reopened = QueryEmbeddingCache(context)
            try {
                assertArrayEquals(vector, reopened.get(model, first), 0f)
                assertNull(reopened.get(model, ExpandedSearchQuery("cat", "v2")))
                reopened.put(model, ExpandedSearchQuery("cat", "v2"), vector)
                assertNull(reopened.get(model, first))
            } finally {
                reopened.close()
            }
        }

    @Test
    fun rejectsInvalidVectorsAndEvictsCorruptCachedBytes() = withCache { cache, model, _ ->
        val query = ExpandedSearchQuery("cat", "v1")
        val vector = FloatArray(model.dimension) { 0.25f }
        cache.put(model, query, vector)
        assertThrows(IllegalArgumentException::class.java) {
            cache.put(model, query, floatArrayOf(1f))
        }
        assertThrows(IllegalArgumentException::class.java) {
            cache.put(model, query, FloatArray(model.dimension) { Float.NaN })
        }
        assertArrayEquals(vector, cache.get(model, query), 0f)
        cache.writableDatabase.execSQL("UPDATE embeddings SET vector = X'00'")
        assertNull(cache.get(model, query))
        assertEqualsZeroRows(cache)
        cache.put(model, query, vector)
        cache.clear()
        assertNull(cache.get(model, query))
    }

    private fun assertEqualsZeroRows(cache: QueryEmbeddingCache) {
        cache.readableDatabase.rawQuery("SELECT COUNT(*) FROM embeddings", null).use {
            it.moveToFirst()
            org.junit.Assert.assertEquals(0, it.getInt(0))
        }
    }
}

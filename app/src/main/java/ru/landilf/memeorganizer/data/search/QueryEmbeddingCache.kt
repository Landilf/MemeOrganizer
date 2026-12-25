package ru.landilf.memeorganizer.data.search

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import ru.landilf.memeorganizer.data.ml.TextModelPackage

/** Disposable, persistent cache; never contains library data or raw queries. */
@Singleton
class QueryEmbeddingCache @Inject constructor(@param:ApplicationContext context: Context) :
    SQLiteOpenHelper(context, "query_embedding_cache.db", null, 1) {
    private var tokenizerIdentity: Pair<Triple<String, Long, Long>, String>? = null

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE embeddings (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, cacheKey TEXT NOT NULL UNIQUE, contract TEXT NOT NULL, vector BLOB NOT NULL)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS embeddings")
        onCreate(db)
    }

    @Synchronized
    fun clear() {
        writableDatabase.delete("embeddings", null, null)
    }

    @Synchronized
    internal fun get(model: TextModelPackage, query: ExpandedSearchQuery): FloatArray? {
        val contract = contract(model, query.version)
        val key = digest("$contract\u0000${query.value}".toByteArray())
        val db = writableDatabase
        db.beginTransaction()
        try {
            val bytes =
                db.rawQuery("SELECT vector FROM embeddings WHERE cacheKey = ?", arrayOf(key)).use {
                    cursor ->
                    if (cursor.moveToFirst()) cursor.getBlob(0) else null
                }
            if (bytes == null || bytes.size != model.dimension * Float.SIZE_BYTES) {
                if (bytes != null) db.delete("embeddings", "cacheKey = ?", arrayOf(key))
                db.setTransactionSuccessful()
                return null
            }
            val vector = EmbeddingCodec.decode(bytes, model.dimension)
            if (vector.any { !it.isFinite() }) {
                db.delete("embeddings", "cacheKey = ?", arrayOf(key))
                db.setTransactionSuccessful()
                return null
            }
            db.delete("embeddings", "cacheKey = ?", arrayOf(key))
            db.insertOrThrow("embeddings", null, values(key, contract, bytes))
            db.setTransactionSuccessful()
            return vector
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    internal fun put(model: TextModelPackage, query: ExpandedSearchQuery, vector: FloatArray) {
        require(vector.size == model.dimension && vector.all { it.isFinite() })
        val contract = contract(model, query.version)
        val key = digest("$contract\u0000${query.value}".toByteArray())
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("embeddings", "contract != ? OR cacheKey = ?", arrayOf(contract, key))
            db.insertOrThrow(
                "embeddings",
                null,
                values(key, contract, EmbeddingCodec.encode(vector)),
            )
            db.execSQL(
                "DELETE FROM embeddings WHERE id IN (SELECT id FROM embeddings ORDER BY id DESC LIMIT -1 OFFSET 1024)"
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun values(key: String, contract: String, vector: ByteArray) =
        ContentValues().apply {
            put("cacheKey", key)
            put("contract", contract)
            put("vector", vector)
        }

    private fun contract(model: TextModelPackage, expansionVersion: String): String {
        val file = model.tokenizerFile
        val identity = Triple(file.canonicalPath, file.length(), file.lastModified())
        val tokenizerHash =
            tokenizerIdentity?.takeIf { it.first == identity }?.second
                ?: hashFile(file).also { tokenizerIdentity = identity to it }
        return digest(
            listOf(
                    "query-cache-v1",
                    model.modelSha256,
                    tokenizerHash,
                    model.queryPrefix,
                    model.dimension,
                    model.maxLength,
                    model.paddingTokenId,
                    expansionVersion,
                )
                .joinToString("\u0000")
                .toByteArray()
        )
    }

    private fun hashFile(file: File): String {
        val hash = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                hash.update(buffer, 0, count)
            }
        }
        return hash.digest().toHex()
    }

    private fun digest(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it.toInt() and 0xff) }
}

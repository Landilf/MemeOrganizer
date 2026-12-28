package ru.landilf.memeorganizer.data.storage.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import ru.landilf.memeorganizer.data.storage.entities.search.TextEmbeddingEntity

data class SearchDocumentRow(val memeId: Long, val description: String, val tags: String)

@Dao
interface TextEmbeddingDao {
    @Query("DELETE FROM text_embeddings") suspend fun deleteAll()

    @Query("SELECT COALESCE(SUM(length(embedding)), 0) FROM text_embeddings")
    suspend fun payloadBytes(): Long

    @Query(
        """
        SELECT memes.id AS memeId, memes.description AS description,
               COALESCE(GROUP_CONCAT(tags.name, char(31)), '') AS tags
        FROM memes
        LEFT JOIN meme_tags ON memes.id = meme_tags.memeId
        LEFT JOIN tags ON tags.id = meme_tags.tagId
        WHERE memes.trashedAtMillis IS NULL
        GROUP BY memes.id
        ORDER BY memes.id
        """
    )
    suspend fun searchDocuments(): List<SearchDocumentRow>

    @Query(
        """
        SELECT memes.id AS memeId, memes.description AS description,
               COALESCE(GROUP_CONCAT(tags.name, char(31)), '') AS tags
        FROM memes
        LEFT JOIN meme_tags ON memes.id = meme_tags.memeId
        LEFT JOIN tags ON tags.id = meme_tags.tagId
        WHERE memes.trashedAtMillis IS NULL AND memes.id = :memeId
        GROUP BY memes.id
        """
    )
    suspend fun searchDocument(memeId: Long): SearchDocumentRow?

    @Query("SELECT * FROM text_embeddings WHERE memeId = :memeId")
    suspend fun getByMemeId(memeId: Long): TextEmbeddingEntity?

    @Query(
        "SELECT memeId FROM text_embeddings WHERE modelSha256 = :modelSha256 AND memeId IN (SELECT id FROM memes WHERE trashedAtMillis IS NULL)"
    )
    suspend fun idsByModel(modelSha256: String): List<Long>

    @Query(
        "SELECT * FROM text_embeddings WHERE modelSha256 = :modelSha256 AND memeId IN (SELECT id FROM memes WHERE trashedAtMillis IS NULL)"
    )
    suspend fun getByModel(modelSha256: String): List<TextEmbeddingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(entity: TextEmbeddingEntity)

    @Query("DELETE FROM text_embeddings WHERE memeId = :memeId")
    suspend fun deleteByMemeId(memeId: Long)
}

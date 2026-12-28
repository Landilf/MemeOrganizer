package ru.landilf.memeorganizer.data.storage.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import ru.landilf.memeorganizer.data.storage.entities.search.ExtractedTextChunkEntity

@Dao
interface ExtractedTextChunkDao {
    @Query("SELECT COALESCE(SUM(length(CAST(text AS BLOB))), 0) FROM extracted_text_chunks")
    suspend fun payloadBytes(): Long

    @Query(
        "SELECT * FROM extracted_text_chunks WHERE memeId IN (SELECT id FROM memes WHERE trashedAtMillis IS NULL) ORDER BY memeId, source, timestampMs ASC, id ASC"
    )
    suspend fun getAll(): List<ExtractedTextChunkEntity>

    @Query(
        """
        SELECT * FROM extracted_text_chunks
        WHERE memeId = :memeId
        ORDER BY source, timestampMs ASC, id ASC
        """
    )
    suspend fun getForMeme(memeId: Long): List<ExtractedTextChunkEntity>

    @Query(
        """
        SELECT * FROM extracted_text_chunks
        WHERE memeId IN (:memeIds) AND source = :source
        ORDER BY memeId, timestampMs, id
        """
    )
    suspend fun getForSource(memeIds: List<Long>, source: String): List<ExtractedTextChunkEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(chunks: List<ExtractedTextChunkEntity>)

    @Query("DELETE FROM extracted_text_chunks WHERE memeId = :memeId AND source = :source")
    suspend fun deleteForMemeAndSource(memeId: Long, source: String)

    @androidx.room.Transaction
    suspend fun replaceForMemeAndSource(
        memeId: Long,
        source: String,
        chunks: List<ExtractedTextChunkEntity>,
    ) {
        require(chunks.all { it.memeId == memeId && it.source == source })
        deleteForMemeAndSource(memeId, source)
        if (chunks.isNotEmpty()) insertAll(chunks)
    }

    @Query("DELETE FROM extracted_text_chunks") suspend fun deleteAll()
}

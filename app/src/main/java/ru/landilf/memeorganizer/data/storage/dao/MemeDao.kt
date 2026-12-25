package ru.landilf.memeorganizer.data.storage.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeEntity

@Dao
interface MemeDao {
    @Query("SELECT * FROM memes ORDER BY addedAtMillis DESC, id DESC")
    fun observeMemes(): Flow<List<MemeEntity>>

    @Query("SELECT * FROM memes WHERE contentHash = :hash LIMIT 1")
    suspend fun findByHash(hash: String): MemeEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(meme: MemeEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(memes: List<MemeEntity>): List<Long>

    @Query("SELECT * FROM memes WHERE id = :id") suspend fun getById(id: Long): MemeEntity?

    @Query("SELECT * FROM memes WHERE id IN (:ids)")
    suspend fun getIdBatch(ids: List<Long>): List<MemeEntity>

    @androidx.room.Transaction
    suspend fun getByIds(ids: List<Long>): List<MemeEntity> =
        ids.distinct().chunked(500).flatMap { getIdBatch(it) }

    @Query("SELECT * FROM memes ORDER BY id") suspend fun getAll(): List<MemeEntity>

    @Query("UPDATE memes SET description = :description WHERE id = :id")
    suspend fun updateDescription(id: Long, description: String): Int

    @Query("UPDATE memes SET isFavorite = :isFavorite WHERE id = :id")
    suspend fun updateFavorite(id: Long, isFavorite: Boolean): Int

    @Query(
        "UPDATE memes SET lastUsedAtMillis = :usedAtMillis, usageCount = usageCount + 1 WHERE id = :id"
    )
    suspend fun markUsed(id: Long, usedAtMillis: Long): Int

    @Query("DELETE FROM memes WHERE id = :id") suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM memes") suspend fun deleteAll()
}

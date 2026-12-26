package ru.landilf.memeorganizer.data.storage.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeTagEntity
import ru.landilf.memeorganizer.data.storage.entities.meme.TagEntity

data class TagUsage(
    val id: Long,
    val name: String,
    val normalizedName: String,
    val usageCount: Int,
)

data class MemeTagSnapshot(val memeId: Long, val name: String)

@Dao
interface TagDao {
    @Query(
        "SELECT tags.id, tags.name, tags.normalizedName, COUNT(meme_tags.memeId) AS usageCount FROM tags LEFT JOIN meme_tags ON tags.id = meme_tags.tagId AND meme_tags.memeId IN (SELECT id FROM memes WHERE trashedAtMillis IS NULL) GROUP BY tags.id"
    )
    fun observeTags(): Flow<List<TagUsage>>

    @Query(
        "SELECT tags.name FROM tags INNER JOIN meme_tags ON tags.id = meme_tags.tagId WHERE meme_tags.memeId = :memeId ORDER BY tags.name"
    )
    suspend fun getMemeTags(memeId: Long): List<String>

    @Query("SELECT * FROM tags WHERE normalizedName = :name LIMIT 1")
    suspend fun findByName(name: String): TagEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertTag(tag: TagEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertLink(link: MemeTagEntity)

    @Query("DELETE FROM meme_tags WHERE memeId = :memeId") suspend fun clearLinks(memeId: Long)

    @Query(
        """
        SELECT meme_tags.memeId AS memeId, tags.name AS name
        FROM meme_tags
        INNER JOIN tags ON tags.id = meme_tags.tagId
        ORDER BY meme_tags.memeId, tags.name
        """
    )
    suspend fun getAllMemeTags(): List<MemeTagSnapshot>

    @Query("DELETE FROM tags") suspend fun deleteAll()
}

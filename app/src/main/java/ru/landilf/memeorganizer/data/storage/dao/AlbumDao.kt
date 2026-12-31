package ru.landilf.memeorganizer.data.storage.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import ru.landilf.memeorganizer.data.storage.entities.album.AlbumEntity
import ru.landilf.memeorganizer.data.storage.entities.album.AlbumMemeEntity
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeEntity

data class AlbumMemeSnapshot(val albumId: Long, val memeId: Long)

data class AlbumWithCover(
    @Embedded val album: AlbumEntity,
    val coverMemeId: Long?,
    val itemCount: Int,
)

@Dao
interface AlbumDao {
    @Query("SELECT albumId, memeId FROM album_memes ORDER BY albumId, rowid")
    suspend fun allLinksIncludingTrash(): List<AlbumMemeSnapshot>

    @Query(
        """
        SELECT albums.*, (
            SELECT memeId FROM album_memes
            WHERE albumId = albums.id AND memeId IN (SELECT id FROM memes WHERE trashedAtMillis IS NULL)
            ORDER BY rowid DESC LIMIT 1
        ) AS coverMemeId, (
            SELECT COUNT(*) FROM album_memes AS links
            JOIN memes ON memes.id = links.memeId
            WHERE links.albumId = albums.id AND memes.trashedAtMillis IS NULL
        ) AS itemCount
        FROM albums ORDER BY createdAtMillis DESC, id DESC
        """
    )
    fun observeAlbums(): Flow<List<AlbumWithCover>>

    @Query("SELECT * FROM albums ORDER BY id") suspend fun getAll(): List<AlbumEntity>

    @Query(
        "SELECT albumId, memeId FROM album_memes WHERE memeId IN (SELECT id FROM memes WHERE trashedAtMillis IS NULL) ORDER BY albumId, rowid"
    )
    suspend fun getAllMemeLinks(): List<AlbumMemeSnapshot>

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(album: AlbumEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMemeLinks(links: List<AlbumMemeEntity>)

    @androidx.room.Transaction
    suspend fun insertWithMemes(album: AlbumEntity, memeIds: Set<Long>): Boolean {
        val albumId = insert(album)
        if (albumId == -1L) return false
        addMemes(albumId, memeIds)
        return true
    }

    suspend fun addMemes(albumId: Long, memeIds: Set<Long>) {
        if (memeIds.isEmpty()) return
        insertMemeLinks(memeIds.map { AlbumMemeEntity(albumId, it) })
    }

    @Query(
        """
        UPDATE OR IGNORE albums SET name = :name, normalizedName = :normalizedName,
            hideFromHome = :hideFromHome WHERE id = :albumId
        """
    )
    suspend fun edit(
        albumId: Long,
        name: String,
        normalizedName: String,
        hideFromHome: Boolean,
    ): Int

    @Query("DELETE FROM albums WHERE id IN (:ids)") suspend fun deleteBatch(ids: List<Long>)

    @androidx.room.Transaction
    suspend fun deleteAlbums(ids: Set<Long>) {
        ids.chunked(500).forEach { deleteBatch(it) }
    }

    @Query(
        """
        SELECT albumId, memeId FROM album_memes
        INNER JOIN memes ON memes.id = album_memes.memeId
        WHERE albumId IN (:ids) AND memes.trashedAtMillis IS NULL
        """
    )
    fun observeMemeIds(ids: List<Long>): Flow<List<AlbumMemeSnapshot>>

    @Query("DELETE FROM albums") suspend fun deleteAll()

    @Query("DELETE FROM album_memes WHERE albumId = :albumId AND memeId IN (:memeIds)")
    suspend fun deleteLinkBatch(albumId: Long, memeIds: List<Long>)

    @androidx.room.Transaction
    suspend fun deleteMemeLinks(albumId: Long, memeIds: Set<Long>) {
        memeIds.chunked(500).forEach { deleteLinkBatch(albumId, it) }
    }

    @Query(
        """
        SELECT memes.*
        FROM memes
        INNER JOIN album_memes ON memes.id = album_memes.memeId
        WHERE memes.trashedAtMillis IS NULL AND album_memes.albumId = :albumId
        ORDER BY memes.addedAtMillis DESC, memes.id DESC
        """
    )
    fun observeMemes(albumId: Long): Flow<List<MemeEntity>>
}

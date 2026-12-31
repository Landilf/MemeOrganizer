package ru.landilf.memeorganizer.data.backup

import ru.landilf.memeorganizer.data.storage.dao.AlbumDao
import ru.landilf.memeorganizer.data.storage.dao.MemeDao
import ru.landilf.memeorganizer.data.storage.dao.TagDao
import ru.landilf.memeorganizer.data.storage.entities.album.AlbumEntity
import ru.landilf.memeorganizer.data.storage.entities.album.AlbumMemeEntity
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeEntity
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeTagEntity
import ru.landilf.memeorganizer.data.storage.entities.meme.TagEntity
import ru.landilf.memeorganizer.domain.model.album.AlbumNameRules
import ru.landilf.memeorganizer.domain.model.backup.LibraryBackupSummary
import ru.landilf.memeorganizer.domain.model.backup.RestorePreview
import ru.landilf.memeorganizer.domain.model.meme.MemeTextRules

/** Call inside the caller's Room transaction so all related tables share one revision. */
internal class LibrarySnapshotStore(
    private val memeDao: MemeDao,
    private val tagDao: TagDao,
    private val albumDao: AlbumDao,
) {
    suspend fun createSnapshot(includeTrash: Boolean = false): LibraryBackupSnapshot {
        val memes = if (includeTrash) memeDao.includingTrash() else memeDao.getAll()
        val tagsByMemeId = tagDao.getAllMemeTags().groupBy({ it.memeId }, { it.name })
        val albums = albumDao.getAll()
        val memeHashById = memes.associate { it.id to it.contentHash }
        val albumMemeHashes =
            (if (includeTrash) albumDao.allLinksIncludingTrash() else albumDao.getAllMemeLinks())
                .groupBy({ it.albumId }, { link -> requireNotNull(memeHashById[link.memeId]) })
        return LibraryBackupSnapshot(
            memes =
                memes.map { meme ->
                    BackupMeme(
                        contentHash = meme.contentHash,
                        fileName = meme.fileName,
                        mediaType = meme.mediaType,
                        mimeType = meme.mimeType,
                        addedAtMillis = meme.addedAtMillis,
                        description = meme.description,
                        tags = tagsByMemeId[meme.id].orEmpty(),
                        isFavorite = meme.isFavorite,
                        lastUsedAtMillis = meme.lastUsedAtMillis,
                        usageCount = meme.usageCount,
                        storedFileName = meme.storedFileName,
                    )
                },
            albums =
                albums.map { album ->
                    BackupAlbum(
                        name = album.name,
                        createdAtMillis = album.createdAtMillis,
                        hideFromHome = album.hideFromHome,
                        memeHashes = albumMemeHashes[album.id].orEmpty(),
                    )
                },
        )
    }

    suspend fun describe(snapshot: LibraryBackupSnapshot, createdAt: Long = 0): RestorePreview {
        val active = createSnapshot()
        val all = createSnapshot(true)
        val hashes = all.memes.mapTo(hashSetOf()) { it.contentHash }
        return RestorePreview(
            LibraryBackupSummary(snapshot.memes.size, snapshot.albums.size),
            LibraryBackupSummary(active.memes.size, active.albums.size),
            hashes.size - active.memes.size,
            snapshot.memes.count { it.contentHash !in hashes },
            createdAt,
            snapshot.revision(),
            active.revision() + all.revision(),
        )
    }

    suspend fun replace(snapshot: LibraryBackupSnapshot) {
        albumDao.deleteAll()
        memeDao.deleteAll()
        tagDao.deleteAll()

        insertSnapshot(snapshot)
    }

    suspend fun insertSnapshot(snapshot: LibraryBackupSnapshot) {
        val restoredMemes =
            snapshot.memes.map { meme ->
                MemeEntity(
                    fileName = meme.fileName,
                    mediaType = meme.mediaType,
                    mimeType = meme.mimeType,
                    addedAtMillis = meme.addedAtMillis,
                    contentHash = meme.contentHash,
                    storedFileName = meme.storedFileName,
                    description = meme.description,
                    isFavorite = meme.isFavorite,
                    lastUsedAtMillis = meme.lastUsedAtMillis,
                    usageCount = meme.usageCount,
                )
            }
        val restoredIds = memeDao.insertAll(restoredMemes)
        val memeIdByHash = snapshot.memes.map { it.contentHash }.zip(restoredIds).toMap()
        val tagIdByNormalizedName = mutableMapOf<String, Long>()
        snapshot.memes.forEach { meme ->
            val memeId = requireNotNull(memeIdByHash[meme.contentHash])
            meme.tags.forEach { name ->
                val normalized = MemeTextRules.normalizeTag(name)
                val tagId =
                    tagIdByNormalizedName.getOrPut(normalized) {
                        tagDao.findByName(normalized)?.id
                            ?: tagDao.insertTag(TagEntity(name = name, normalizedName = normalized))
                    }
                tagDao.insertLink(MemeTagEntity(memeId, tagId))
            }
        }
        val albums = albumDao.getAll().associateBy { it.normalizedName }
        snapshot.albums.forEach { album ->
            val albumId =
                albums[AlbumNameRules.normalize(album.name)]?.id
                    ?: albumDao.insert(
                        AlbumEntity(
                            name = album.name,
                            normalizedName = AlbumNameRules.normalize(album.name),
                            createdAtMillis = album.createdAtMillis,
                            hideFromHome = album.hideFromHome,
                        )
                    )
            check(albumId != -1L) { "Cannot restore album: ${album.name}" }
            albumDao.insertMemeLinks(
                album.memeHashes.map { hash ->
                    AlbumMemeEntity(albumId, requireNotNull(memeIdByHash[hash]))
                }
            )
        }
    }
}

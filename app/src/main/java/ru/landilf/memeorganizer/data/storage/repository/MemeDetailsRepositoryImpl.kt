package ru.landilf.memeorganizer.data.storage.repository

import android.content.Context
import androidx.room.withTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import ru.landilf.memeorganizer.core.logging.LightLogStore
import ru.landilf.memeorganizer.core.media.playbackCopyFile
import ru.landilf.memeorganizer.data.backup.libraryFiles
import ru.landilf.memeorganizer.data.storage.database.AppDatabase
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeTagEntity
import ru.landilf.memeorganizer.data.storage.entities.meme.TagEntity
import ru.landilf.memeorganizer.domain.model.meme.MemeDetails
import ru.landilf.memeorganizer.domain.model.meme.MemeTextRules
import ru.landilf.memeorganizer.domain.model.meme.TagSuggestion
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingStatus
import ru.landilf.memeorganizer.domain.repository.MemeDetailsRepository
import ru.landilf.memeorganizer.domain.repository.MemeThumbnailRepository

class MemeDetailsRepositoryImpl
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val database: AppDatabase,
    private val lightLog: LightLogStore,
    private val thumbnailRepository: MemeThumbnailRepository,
) : MemeDetailsRepository {
    private val memes
        get() = database.memeDao()

    private val tags
        get() = database.tagDao()

    override fun observeTags() =
        tags.observeTags().map { list -> list.map { TagSuggestion(it.name, it.usageCount) } }

    override suspend fun load(memeId: Long): MemeDetails =
        database.withTransaction {
            val meme = requireNotNull(memes.getById(memeId))
            MemeDetails(meme.description, tags.getMemeTags(memeId))
        }

    override suspend fun save(memeId: Long, details: MemeDetails) {
        val normalizedTags = details.tags.map(String::trim)
        val hash =
            database.withTransaction {
                MemeTextRules.validate(details.description, normalizedTags)
                val meme = requireNotNull(memes.getById(memeId))
                check(memes.updateDescription(memeId, details.description) == 1)
                tags.clearLinks(memeId)
                normalizedTags.forEach { name ->
                    val normalized = MemeTextRules.normalizeTag(name)
                    val existing = tags.findByName(normalized)
                    val id =
                        existing?.id
                            ?: tags
                                .insertTag(TagEntity(name = name, normalizedName = normalized))
                                .let {
                                    if (it == -1L) requireNotNull(tags.findByName(normalized)).id
                                    else it
                                }
                    tags.insertLink(MemeTagEntity(memeId, id))
                }
                meme.contentHash
            }
        lightLog.record(
            "meme_annotation",
            JSONObject()
                .put("file_hash", hash)
                .put("description", details.description)
                .put("tags", JSONArray(normalizedTags))
                .put("annotation_source", "user"),
        )
    }

    override suspend fun setFavorite(memeId: Long, isFavorite: Boolean) =
        withContext(Dispatchers.IO) { check(memes.updateFavorite(memeId, isFavorite) == 1) }

    override suspend fun markUsed(memeId: Long) =
        withContext(Dispatchers.IO) {
            check(memes.markUsed(memeId, System.currentTimeMillis()) == 1)
        }

    private suspend fun detachPending(id: Long) {
        val indexing = database.mediaIndexingDao().getByMemeId(id)
        if (
            indexing?.status == MediaIndexingStatus.Pending.storageValue ||
                indexing?.status == MediaIndexingStatus.Running.storageValue
        ) {
            indexing.runId?.let { runId ->
                database.mediaIndexingRunDao().removePendingItem(runId, System.currentTimeMillis())
            }
            database.mediaIndexingDao().deleteByMemeId(id)
        }
    }

    override suspend fun delete(memeIds: Set<Long>, toTrash: Boolean) {
        if (!toTrash) return removeFiles(memeIds, fromTrash = false)
        val now = System.currentTimeMillis()
        database.withTransaction {
            for (id in memeIds) {
                if (memes.moveToTrash(id, now) == 1) detachPending(id)
            }
        }
    }

    suspend fun restore(ids: Set<Long>) =
        database.withTransaction { ids.chunked(500).forEach { memes.restore(it) } }

    suspend fun purge(ids: Set<Long>, cutoff: Long = Long.MAX_VALUE) =
        removeFiles(ids, fromTrash = true, cutoff = cutoff)

    private suspend fun removeFiles(
        ids: Set<Long>,
        fromTrash: Boolean,
        cutoff: Long = Long.MAX_VALUE,
    ) =
        withContext(Dispatchers.IO) {
            for (id in ids) {
                currentCoroutineContext().ensureActive()
                // Complete or roll back each staged file even if the screen or worker stops.
                withContext(NonCancellable) {
                    libraryFiles.withLock { removeOne(id, fromTrash, cutoff) }
                }
            }
        }

    private suspend fun removeOne(id: Long, fromTrash: Boolean, cutoff: Long) {
        val pending = File(context.filesDir, "memes/.delete-id-$id")
        var staged: File? = null
        val removed =
            try {
                database.withTransaction {
                    val meme =
                        (if (fromTrash) memes.trashed(id) else memes.getById(id))
                            ?: return@withTransaction null
                    if (fromTrash && requireNotNull(meme.trashedAtMillis) > cutoff)
                        return@withTransaction null
                    val file = File(context.filesDir, "memes/${meme.storedFileName}")
                    if (file.exists()) {
                        if (pending.exists() || !file.renameTo(pending))
                            throw java.io.IOException("Cannot remove file")
                        staged = file
                    }
                    detachPending(id)
                    check(memes.deleteById(id) == 1)
                    file
                }
            } catch (error: Exception) {
                staged?.let { file ->
                    if (!pending.renameTo(file))
                        error.addSuppressed(java.io.IOException("Cannot restore file"))
                }
                throw error
            } ?: return
        if (staged != null && !pending.delete())
            throw java.io.IOException("Cannot remove file copy")
        playbackCopyFile(context, removed).delete()
        thumbnailRepository.delete(removed.name)
    }
}

package ru.landilf.memeorganizer.data.storage.repository

import android.content.Context
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import ru.landilf.memeorganizer.data.storage.dao.MemeDao
import ru.landilf.memeorganizer.data.storage.mappers.meme.MemeStorageMapper
import ru.landilf.memeorganizer.domain.model.importing.MediaItem
import ru.landilf.memeorganizer.domain.repository.TrashRepository

internal class TrashRepositoryImpl
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val memes: MemeDao,
    private val mapper: MemeStorageMapper,
    private val details: MemeDetailsRepositoryImpl,
) : TrashRepository {
    override fun observeTrash() =
        memes
            .observeTrash()
            .map { rows ->
                rows.map { row ->
                    val file = File(context.filesDir, "memes/${row.storedFileName}")
                    MediaItem(
                        uri = file.toUri().toString(),
                        name = row.fileName,
                        type = row.mimeType,
                        bytes = file.length(),
                        time = requireNotNull(row.trashedAtMillis),
                        trashId = row.id,
                    )
                }
            }
            .flowOn(Dispatchers.IO)

    override suspend fun getTrashed(id: Long) = memes.trashed(id)?.let(mapper::toDomain)

    override suspend fun restore(ids: Set<Long>) = details.restore(ids)

    override suspend fun purge(ids: Set<Long>) = details.purge(ids)
}

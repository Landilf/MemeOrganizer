package ru.landilf.memeorganizer.data.media

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.MediaStore.Files.FileColumns as Column
import android.provider.OpenableColumns
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import javax.inject.Inject
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import ru.landilf.memeorganizer.data.storage.dao.MemeDao
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeEntity
import ru.landilf.memeorganizer.domain.model.importing.MediaItem
import ru.landilf.memeorganizer.domain.model.importing.Original
import ru.landilf.memeorganizer.domain.repository.DeviceMediaRepository

internal suspend fun InputStream.mediaHash(): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(65536)
    while (true) {
        currentCoroutineContext().ensureActive()
        val count = read(buffer)
        if (count < 0) break
        digest.update(buffer, 0, count)
    }
    return digest.digest().toHexString()
}

internal class DeviceMedia
@Inject
constructor(@param:ApplicationContext private val context: Context, private val memes: MemeDao) :
    DeviceMediaRepository {
    private val resolver = context.contentResolver

    private fun local(row: MemeEntity) = File(context.filesDir, "memes/${row.storedFileName}")

    // One cursor per browsing session. Only the next page is materialized on scroll.
    override suspend fun browse(
        album: String?,
        albumsOnly: Boolean,
        scan: Boolean,
        page: suspend (List<MediaItem>, Boolean, Int) -> Unit,
    ) {
        val library = if (scan) memes.getAll() else emptyList()
        val sizes = library.mapTo(hashSetOf()) { local(it).length() }
        val byHash = library.associateBy { it.contentHash }
        val verified = mutableSetOf<String>()
        val albumSizes = mutableMapOf<String, Int>()
        val batch = mutableListOf<MediaItem>()
        var skipped = 0
        val projection =
            arrayOf(
                Column._ID,
                Column.DISPLAY_NAME,
                Column.MIME_TYPE,
                Column.SIZE,
                Column.DATE_ADDED,
                "bucket_id",
                "bucket_display_name",
                Column.MEDIA_TYPE,
            )
        val selection =
            "${Column.MEDIA_TYPE} IN (${Column.MEDIA_TYPE_IMAGE},${Column.MEDIA_TYPE_VIDEO})" +
                if (album != null) " AND bucket_id = ?" else ""
        val cursor =
            checkNotNull(
                resolver.query(
                    MediaStore.Files.getContentUri("external"),
                    projection,
                    selection,
                    album?.let { arrayOf(it) },
                    "date_added DESC, _id DESC",
                )
            )
        cursor.use {
            while (it.moveToNext()) {
                currentCoroutineContext().ensureActive()
                val bucket = it.getString(5).orEmpty()
                if (albumsOnly) {
                    if (bucket.isEmpty()) continue
                    val count = (albumSizes[bucket] ?: 0) + 1
                    albumSizes[bucket] = count
                    if (count > 1) continue
                }
                val size = it.getLong(3)
                if (scan && (size <= 0 || size !in sizes)) continue
                val base =
                    if (it.getInt(7) == Column.MEDIA_TYPE_VIDEO)
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                val uri = ContentUris.withAppendedId(base, it.getLong(0))
                val hash =
                    if (scan) {
                        try {
                            // Discovery can use the same accessible bytes as import. Destruction
                            // requires a second, unredacted comparison even if this one matched.
                            val value =
                                checkNotNull(resolver.openInputStream(uri)).use { input ->
                                    input.mediaHash()
                                }
                            val row = byHash[value] ?: continue
                            if (value !in verified) {
                                check(
                                    local(row).inputStream().use { input -> input.mediaHash() } ==
                                        value
                                )
                                verified.add(value)
                            }
                            value
                        } catch (error: kotlinx.coroutines.CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            skipped++
                            continue
                        }
                    } else null
                batch.add(
                    MediaItem(
                        uri.toString(),
                        it.getString(1).orEmpty(),
                        it.getString(2).orEmpty(),
                        size,
                        it.getLong(4) * 1000,
                        bucket,
                        it.getString(6).orEmpty(),
                        hash,
                    )
                )
                if (batch.size == 120 && !scan && !albumsOnly) {
                    page(batch.toList(), false, skipped)
                    batch.clear()
                }
            }
        }
        if (albumsOnly) {
            batch.replaceAll { it.copy(albumSize = albumSizes.getValue(it.album)) }
        }
        page(batch, true, skipped)
    }

    private suspend fun sourceHash(uri: Uri): String {
        // Never authorize deleting an unredacted photo based on a redacted stream.
        val original =
            when {
                Build.VERSION.SDK_INT < 29 -> uri
                uri.authority == MediaStore.AUTHORITY -> MediaStore.setRequireOriginal(uri)
                DocumentsContract.isDocumentUri(context, uri) -> {
                    val equivalent = MediaStore.getMediaUri(context, uri)
                    if (equivalent != null) MediaStore.setRequireOriginal(equivalent) else uri
                }
                else -> uri
            }
        return checkNotNull(resolver.openInputStream(original)).use { it.mediaHash() }
    }

    suspend fun verified(item: Original): Uri? {
        val uri = item.source.toUri()
        val row = memes.findByHash(item.hash) ?: return null
        val length = local(row).length()
        if (row.trashedAtMillis != null || length == 0L) return null
        val size =
            resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
                if (it.moveToFirst()) it.getLong(0) else null
            }
        if (length != size) return null
        if (
            sourceHash(uri) != item.hash ||
                local(row).inputStream().use { it.mediaHash() } != item.hash
        )
            return null
        return uri.takeIf { memes.getById(row.id)?.contentHash == item.hash }
    }
}

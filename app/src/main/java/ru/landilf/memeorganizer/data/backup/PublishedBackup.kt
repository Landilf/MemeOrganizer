package ru.landilf.memeorganizer.data.backup

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import androidx.annotation.RequiresApi
import androidx.core.net.toUri
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import ru.landilf.memeorganizer.domain.model.settings.DEFAULT_BACKUP_PATH

internal fun automaticBackupBaseName() = "meme-organizer-library-backup-auto-${UUID.randomUUID()}"

@RequiresApi(29)
internal class PublishedBackup(
    context: Context,
    private val state: android.content.SharedPreferences,
) {
    private val resolver = context.contentResolver

    fun exists(verify: Boolean = false): Boolean {
        val uri = previous() ?: return false
        return !verify || resolver.matchesBackup(uri, state.getString("hash", null))
    }

    // A row ID can be reused after a media database reset. Never delete by ID alone.
    private fun previous(): Uri? {
        val uri = state.getString("uri", null)?.toUri() ?: return null
        val name = state.getString("name", null) ?: return null
        return owned(uri, name)
    }

    private fun owned(uri: Uri, name: String): Uri? {
        val fields = arrayOf(MediaColumns.DISPLAY_NAME, MediaColumns.RELATIVE_PATH)
        return resolver.query(uri, fields, null, null, null)?.use {
            if (
                it.moveToFirst() &&
                    it.getString(0) == name &&
                    it.getString(1).trimEnd('/') == DEFAULT_BACKUP_PATH
            )
                uri
            else null
        }
    }

    fun prepareFolderViaMediaStore() {
        // Scoped storage may only allow creating the folder through a pending file.
        val pending = insertPending("prepare-${UUID.randomUUID()}.zip")
        check(resolver.delete(pending, null, null) == 1)
    }

    private fun insertPending(name: String): Uri {
        val values =
            ContentValues().apply {
                put(MediaColumns.DISPLAY_NAME, name)
                put(MediaColumns.MIME_TYPE, "application/zip")
                put(MediaColumns.RELATIVE_PATH, "$DEFAULT_BACKUP_PATH/")
                put(MediaColumns.IS_PENDING, 1)
            }
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        return resolver.insert(collection, values) ?: throw IOException("Cannot create backup")
    }

    fun publish(
        keep: Int = 1,
        count: Int = 0,
        revision: String? = null,
        write: (OutputStream) -> Unit,
    ) {
        val name = "${automaticBackupBaseName()}.zip"
        val uri = insertPending(name)
        val digest: String
        try {
            digest = resolver.writeVerifiedBackup(uri, write)
            val values = ContentValues().apply { put(MediaColumns.IS_PENDING, 0) }
            if (resolver.update(uri, values, null, null) != 1)
                throw IOException("Cannot publish backup")
        } catch (error: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw error
        }
        rememberArchive(state, "", uri, name, digest, keep, count, revision) { path, title, hash ->
            if (owned(path, title) != null && resolver.matchesBackup(path, hash)) {
                check(resolver.delete(path, null, null) == 1)
            }
        }
    }
}

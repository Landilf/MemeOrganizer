package ru.landilf.memeorganizer.core.logging

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import android.provider.OpenableColumns
import androidx.annotation.RequiresApi
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.domain.model.settings.DEFAULT_LOG_LOCATION
import ru.landilf.memeorganizer.domain.model.settings.DEFAULT_LOG_PATH

internal class LogCleanupException(cause: Exception) : IOException(cause)

internal class LogArchive(includeMedia: Boolean) {
    val mime = if (includeMedia) "application/zip" else "application/gzip"
    private val stamp =
        LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT))
    private val suffix = "$stamp-${UUID.randomUUID().toString().take(8)}"
    val name =
        if (includeMedia) "meme-organizer-full-debug-$suffix.zip"
        else "meme-organizer-events-$suffix.jsonl.gz"
}

internal class LogExportFolder(private val context: Context) {
    private val resolver = context.contentResolver

    suspend fun rememberTree(uri: Uri): String =
        withContext(Dispatchers.IO) {
            val tree = requireNotNull(DocumentFile.fromTreeUri(context, uri))
            check(tree.isDirectory && tree.canWrite())
            val label = tree.name ?: DocumentsContract.getTreeDocumentId(uri)
            resolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            label
        }

    @RequiresApi(29)
    private fun createPending(archive: LogArchive): Uri {
        val values =
            ContentValues().apply {
                put(MediaColumns.DISPLAY_NAME, archive.name)
                put(MediaColumns.MIME_TYPE, archive.mime)
                put(MediaColumns.RELATIVE_PATH, "$DEFAULT_LOG_PATH/")
                put(MediaColumns.IS_PENDING, 1)
            }
        val files = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        return resolver.insert(files, values) ?: throw IOException("Cannot create log archive")
    }

    private fun displayName(uri: Uri): String? =
        runCatching {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                }
            }
            .getOrNull()

    suspend fun publish(
        directory: String,
        archive: LogArchive,
        write: suspend (Uri) -> Unit,
    ): String =
        withContext(Dispatchers.IO) {
            val standard = directory == DEFAULT_LOG_LOCATION
            val document =
                if (standard) null
                else {
                    val tree = requireNotNull(DocumentFile.fromTreeUri(context, directory.toUri()))
                    tree.createFile(archive.mime, archive.name)
                        ?: throw IOException("Cannot create log document")
                }
            val destination =
                document?.uri
                    ?: if (Build.VERSION.SDK_INT >= 29) createPending(archive)
                    else error("The default log folder requires Android 10 or later")
            try {
                currentCoroutineContext().ensureActive()
                write(destination)
                currentCoroutineContext().ensureActive()
                if (standard && Build.VERSION.SDK_INT >= 29) {
                    val values = ContentValues().apply { put(MediaColumns.IS_PENDING, 0) }
                    check(resolver.update(destination, values, null, null) == 1)
                }
                displayName(destination) ?: archive.name
            } catch (error: Exception) {
                // Only remove the document allocated for this attempt, never an earlier export.
                val removed =
                    runCatching {
                            if (standard) resolver.delete(destination, null, null) == 1
                            else DocumentsContract.deleteDocument(resolver, destination)
                        }
                        .getOrDefault(false)
                if (!removed) throw LogCleanupException(error)
                throw error
            }
        }
}

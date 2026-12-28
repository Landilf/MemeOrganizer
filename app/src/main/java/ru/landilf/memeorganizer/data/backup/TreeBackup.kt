package ru.landilf.memeorganizer.data.backup

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.IOException
import java.io.OutputStream
import java.util.UUID

/**
 * SAF providers need not support renaming. Publish a fresh document before retiring the old one.
 */
internal class TreeBackup(
    context: Context,
    private val directory: Uri,
    private val state: SharedPreferences,
    private val parent: DocumentFile = requireNotNull(DocumentFile.fromTreeUri(context, directory)),
) {
    private val resolver = context.contentResolver
    private val uriKey = "uri:$directory"
    private val nameKey = "name:$directory"

    private val pendingUri = "pendingUri:$directory"
    private val pendingName = "pendingName:$directory"

    private fun clearPending() {
        check(state.edit().remove(pendingUri).remove(pendingName).commit())
    }

    private fun recoverEmptyDocument() {
        val uri = state.getString(pendingUri, null) ?: return
        val name = state.getString(pendingName, null) ?: return
        // A provider can report zero length for unknown sizes. Confirm EOF before deleting.
        try {
            val file = parent.findFile(name)
            if (
                file != null &&
                    file.uri.toString() == uri &&
                    file.isFile &&
                    file.length() == 0L &&
                    resolver.openInputStream(file.uri)?.use { it.read() } == -1
            ) {
                check(file.delete())
            }
        } catch (error: Exception) {
            ru.landilf.memeorganizer.core.logging.AppLogger.app {
                "backup.cleanup.failed type=${error.javaClass.simpleName}"
            }
        }
        clearPending()
    }

    private fun previous(): DocumentFile? {
        val name = state.getString(nameKey, null) ?: return null
        val uri = state.getString(uriKey, null) ?: return null
        return parent.findFile(name)?.takeIf { it.uri.toString() == uri && it.isFile }
    }

    fun exists(verify: Boolean = false): Boolean {
        val document = previous() ?: return false
        return !verify ||
            resolver.matchesBackup(document.uri, state.getString("hash:$directory", null))
    }

    fun publish(
        keep: Int = 1,
        count: Int = 0,
        revision: String? = null,
        write: (OutputStream) -> Unit,
    ) {
        recoverEmptyDocument()
        val old = previous()
        val base = "MemeOrganizer-${UUID.randomUUID()}"
        val document =
            parent.createFile("application/zip", "$base.zip")
                ?: throw IOException("Cannot create backup")
        check(document.uri != old?.uri)
        val name = document.name
        check(name != null && name.startsWith(base) && name.endsWith(".zip", ignoreCase = true))
        val digest: String
        try {
            check(
                state
                    .edit()
                    .putString(pendingUri, document.uri.toString())
                    .putString(pendingName, name)
                    .commit()
            )
            digest = resolver.writeVerifiedBackup(document.uri, write)
        } catch (error: Exception) {
            if (runCatching { document.delete() }.getOrDefault(false)) clearPending()
            throw error
        }
        clearPending()
        rememberArchive(state, ":$directory", document.uri, name, digest, keep, count, revision) {
            uri,
            title,
            hash ->
            val file = parent.findFile(title)
            if (
                file != null && file.uri == uri && file.isFile && resolver.matchesBackup(uri, hash)
            ) {
                check(file.delete())
            }
        }
    }
}

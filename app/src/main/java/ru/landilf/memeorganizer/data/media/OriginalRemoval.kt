package ru.landilf.memeorganizer.data.media

import android.app.PendingIntent
import android.app.RecoverableSecurityException
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.domain.model.importing.Original

internal class OriginalRemoval
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val media: DeviceMedia,
) {
    private val resolver = context.contentResolver

    suspend fun remove(
        items: List<Original>,
        confirm: suspend (PendingIntent) -> Boolean,
    ): Set<Uri> =
        withContext(Dispatchers.IO) {
            val deleted = mutableSetOf<Uri>()
            for (batch in items.distinctBy { it.source }.chunked(100)) {
                val system = mutableListOf<Uri>()
                for (item in batch) {
                    currentCoroutineContext().ensureActive()
                    try {
                        val source = item.source.toUri()
                        if (source.scheme != "content") continue
                        val document = DocumentsContract.isDocumentUri(context, source)
                        if (document) {
                            if (source.authority !in localDocuments || !canDelete(source)) continue
                        } else if (!isMediaItem(source)) continue
                        val uri = media.verified(item) ?: continue
                        when {
                            document ->
                                if (DocumentsContract.deleteDocument(resolver, uri))
                                    deleted.add(uri)
                            Build.VERSION.SDK_INT >= 30 -> system.add(uri)
                            else -> {
                                try {
                                    if (resolver.delete(uri, null, null) == 1) deleted.add(uri)
                                } catch (error: SecurityException) {
                                    if (
                                        Build.VERSION.SDK_INT == 29 &&
                                            error is RecoverableSecurityException
                                    ) {
                                        if (!confirm(error.userAction.actionIntent))
                                            return@withContext deleted
                                        if (
                                            media.verified(item) != null &&
                                                resolver.delete(uri, null, null) == 1
                                        )
                                            deleted.add(uri)
                                    }
                                }
                            }
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        // Revoked access or a changed file leaves the imported copy intact.
                    }
                }
                if (Build.VERSION.SDK_INT >= 30 && system.isNotEmpty()) {
                    val request =
                        runCatching { MediaStore.createDeleteRequest(resolver, system) }.getOrNull()
                            ?: continue
                    if (!confirm(request)) break
                    deleted.addAll(system)
                }
            }
            deleted
        }

    private fun canDelete(uri: Uri): Boolean {
        if (
            context.checkCallingOrSelfUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            ) != PackageManager.PERMISSION_GRANTED
        )
            return false
        val flags = DocumentsContract.Document.COLUMN_FLAGS
        return resolver.query(uri, arrayOf(flags), null, null, null)?.use {
            it.moveToFirst() &&
                it.getInt(0) and DocumentsContract.Document.FLAG_SUPPORTS_DELETE != 0
        } == true
    }

    private fun isMediaItem(uri: Uri): Boolean {
        val parts = uri.pathSegments
        return uri.authority == MediaStore.AUTHORITY &&
            parts.size == 4 &&
            parts[0] == "external" &&
            parts[1] in listOf("images", "video") &&
            parts[2] == "media" &&
            parts[3].toLongOrNull() != null
    }

    private companion object {
        val localDocuments =
            setOf("com.android.externalstorage.documents", "com.android.providers.media.documents")
    }
}

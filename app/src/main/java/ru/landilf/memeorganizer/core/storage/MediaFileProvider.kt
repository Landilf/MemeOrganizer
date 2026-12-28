package ru.landilf.memeorganizer.core.storage

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File

private const val MEDIA_MIME_PARAMETER = "media_mime"

class MediaFileProvider : FileProvider() {
    override fun getType(uri: Uri): String? =
        uri.getQueryParameter(MEDIA_MIME_PARAMETER)?.takeIf {
            it.startsWith("image/") || it.startsWith("video/")
        } ?: super.getType(uri)
}

internal fun mediaContentUri(
    context: Context,
    file: File,
    fileName: String,
    mimeType: String,
): Uri {
    val mimeTypes = MimeTypeMap.getSingleton()
    val extension = mimeTypes.getExtensionFromMimeType(mimeType.lowercase())
    val existingType =
        mimeTypes.getMimeTypeFromExtension(fileName.substringAfterLast('.', "").lowercase())
    val name =
        if (extension != null && !mimeType.equals(existingType, ignoreCase = true)) {
            "$fileName.$extension"
        } else {
            fileName
        }
    return FileProvider.getUriForFile(context, "${context.packageName}.files", file, name)
        .buildUpon()
        .appendQueryParameter(MEDIA_MIME_PARAMETER, mimeType.lowercase())
        .build()
}

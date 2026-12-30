package ru.landilf.memeorganizer.presentation.library

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import java.io.File
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.core.storage.mediaContentUri
import ru.landilf.memeorganizer.domain.model.meme.Meme

internal fun copyMemeToClipboard(context: android.content.Context, meme: Meme): Result<Unit> =
    runCatching {
        val uri = memeContentUri(context, meme)
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(memeClipData(meme, uri))
    }

private fun memeClipData(meme: Meme, uri: Uri): ClipData =
    ClipData(ClipDescription(meme.fileName, arrayOf(meme.mimeType)), ClipData.Item(uri))

internal fun shareMeme(
    context: android.content.Context,
    meme: Meme,
    asFile: Boolean,
    target: ShareTarget?,
): Result<Unit> = runCatching {
    val uri = memeContentUri(context, meme)
    val intent =
        Intent(Intent.ACTION_SEND)
            .setType(if (asFile) FILE_MIME else target?.mime ?: meme.mimeType)
            .setComponent(target?.component)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .apply { clipData = memeClipData(meme, uri) }
    context.startActivity(
        if (target != null) intent
        else Intent.createChooser(intent, context.getString(R.string.library_share_chooser))
    )
}

private fun memeContentUri(context: android.content.Context, meme: Meme): Uri {
    val file = File(File(context.filesDir, "memes"), meme.storedFileName)
    check(file.isFile)
    return mediaContentUri(context, file, meme.fileName, meme.mimeType)
}

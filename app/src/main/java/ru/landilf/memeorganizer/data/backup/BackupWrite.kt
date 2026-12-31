package ru.landilf.memeorganizer.data.backup

import android.content.ContentResolver
import android.net.Uri
import androidx.core.net.toUri
import java.io.IOException
import java.io.OutputStream
import java.security.DigestOutputStream
import java.security.MessageDigest

internal fun ContentResolver.writeVerifiedBackup(uri: Uri, write: (OutputStream) -> Unit): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val output = openOutputStream(uri) ?: throw IOException("Cannot write backup")
    DigestOutputStream(output, digest).buffered().use(write)
    val actual =
        openInputStream(uri)?.buffered()?.use { it.digestBytes() }
            ?: throw IOException("Cannot read backup")
    if (!actual.contentEquals(digest.digest())) throw IOException("Backup verification failed")
    return actual.hex()
}

internal fun ContentResolver.matchesBackup(uri: Uri, expected: String?): Boolean =
    expected != null && openInputStream(uri)?.buffered()?.use { it.digestBytes().hex() } == expected

/**
 * Persist the new head before retiring any file. Unknown and externally changed files are left
 * alone.
 */
internal fun rememberArchive(
    state: android.content.SharedPreferences,
    key: String,
    uri: Uri,
    name: String,
    digest: String,
    keep: Int,
    count: Int,
    revision: String?,
    remove: (Uri, String, String) -> Unit,
) {
    val old =
        (0..2).mapNotNull { i ->
            val suffix = if (i == 0) key else "$key#$i"
            val path = state.getString("uri$suffix", null) ?: return@mapNotNull null
            val title = state.getString("name$suffix", null) ?: return@mapNotNull null
            val hash = state.getString("hash$suffix", null) ?: return@mapNotNull null
            Triple(path.toUri(), title, hash)
        }
    val retain = retention(keep, state.getInt("count$key", 0), count)
    val entries = listOf(Triple(uri, name, digest)) + old
    // Never let a crash associate the previous revision with the newly published ZIP.
    val editor = state.edit().putInt("count$key", count).putString("revision$key", revision)
    for (i in 0..2) {
        val suffix = if (i == 0) key else "$key#$i"
        val item = entries.getOrNull(i)?.takeIf { i < retain }
        editor
            .putString("uri$suffix", item?.first?.toString())
            .putString("name$suffix", item?.second)
            .putString("hash$suffix", item?.third)
    }
    check(editor.commit())
    for ((path, title, hash) in entries.drop(retain)) {
        if (path == uri) continue
        try {
            remove(path, title, hash)
        } catch (error: Exception) {
            ru.landilf.memeorganizer.core.logging.AppLogger.app {
                "backup.cleanup.failed type=${error.javaClass.simpleName}"
            }
        }
    }
}

internal fun retention(keep: Int, previous: Int, current: Int): Int =
    keep.coerceIn(if (previous > 0 && current.toLong() * 2 <= previous) 2 else 1, 3)

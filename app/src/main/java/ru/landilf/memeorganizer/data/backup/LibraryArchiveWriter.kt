package ru.landilf.memeorganizer.data.backup

import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal fun writeArchive(
    mediaDirectory: File,
    output: java.io.OutputStream,
    snapshot: LibraryBackupSnapshot,
    advance: (Int) -> Unit = {},
) {
    ZipOutputStream(output).use { zip ->
        zip.setLevel(java.util.zip.Deflater.BEST_SPEED)
        zip.writeTextEntry(MANIFEST_ENTRY, snapshot.toJson().toString())
        snapshot.memes.forEach { meme ->
            val media = File(mediaDirectory, meme.storedFileName)
            check(media.isFile) { "Media file is missing: ${meme.contentHash}" }
            zip.writeFileEntry(mediaEntryName(meme.contentHash), media, advance)
        }
    }
}

private fun ZipOutputStream.writeTextEntry(name: String, value: String) {
    putNextEntry(ZipEntry(name))
    val bytes = value.toByteArray(Charsets.UTF_8)
    require(bytes.size <= MAX_MANIFEST_BYTES)
    write(bytes)
    closeEntry()
}

private fun ZipOutputStream.writeFileEntry(name: String, file: File, advance: (Int) -> Unit) {
    putNextEntry(ZipEntry(name))
    try {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
                write(buffer, 0, n)
                advance(n)
            }
        }
        check(mediaEntryName(digest.digest().hex()) == name) { "Media hash mismatch" }
    } finally {
        closeEntry()
    }
}

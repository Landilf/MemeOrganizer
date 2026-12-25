package ru.landilf.memeorganizer.data.backup

import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import org.json.JSONArray
import org.json.JSONObject
import ru.landilf.memeorganizer.domain.model.album.AlbumNameRules
import ru.landilf.memeorganizer.domain.model.meme.MemeMediaType
import ru.landilf.memeorganizer.domain.model.meme.MemeTextRules

private const val FORMAT = "meme-organizer-library-backup"
private const val FORMAT_VERSION = 1
internal const val MANIFEST_ENTRY = "manifest.json"
private val HASH_REGEX = Regex("[0-9a-f]{64}")
private val FILE_NAME_REGEX = Regex("[A-Za-z0-9-]{1,64}")

internal fun mediaEntryName(contentHash: String): String = "media/$contentHash"

internal fun stageBackup(zip: ZipFile, candidateDirectory: File): LibraryBackupSnapshot {
    val backup = readSnapshot(zip)
    val snapshot =
        backup.copy(
            memes = backup.memes.map { it.copy(storedFileName = UUID.randomUUID().toString()) }
        )
    extractMedia(zip, snapshot, candidateDirectory)
    return snapshot
}

private fun readSnapshot(zip: ZipFile): LibraryBackupSnapshot {
    val entries = buildList {
        val enumeration = zip.entries()
        while (enumeration.hasMoreElements()) add(enumeration.nextElement())
    }
    val manifest =
        entries.singleOrNull { it.name == MANIFEST_ENTRY } ?: error("Backup manifest is missing")
    require(!manifest.isDirectory) { "Backup manifest is invalid" }
    val root = zip.getInputStream(manifest).bufferedReader().use { JSONObject(it.readText()) }
    return LibraryBackupSnapshot.fromJson(root).also { snapshot ->
        snapshot.validate(entries.map(ZipEntry::getName).toSet())
    }
}

internal fun LibraryBackupSnapshot.toJson(): JSONObject =
    JSONObject()
        .put("format", FORMAT)
        .put("version", FORMAT_VERSION)
        .put("created_at_ms", System.currentTimeMillis())
        .put("memes", JSONArray(memes.map(BackupMeme::toJson)))
        .put("albums", JSONArray(albums.map(BackupAlbum::toJson)))

internal data class LibraryBackupSnapshot(
    val memes: List<BackupMeme>,
    val albums: List<BackupAlbum>,
) {
    fun validate(entryNames: Set<String>) {
        require(memes.map(BackupMeme::contentHash).distinct().size == memes.size) {
            "Backup contains duplicate media"
        }
        require(memes.map(BackupMeme::storedFileName).distinct().size == memes.size) {
            "Backup contains duplicate media filenames"
        }
        val hashes = memes.map(BackupMeme::contentHash).toSet()
        memes.forEach { meme ->
            require(HASH_REGEX.matches(meme.contentHash)) { "Invalid media hash" }
            require(meme.storedFileName.matches(FILE_NAME_REGEX)) { "Invalid media filename" }
            require(meme.mediaType in MemeMediaType.entries.map { it.name }) {
                "Unsupported media type"
            }
            MemeTextRules.validate(meme.description, meme.tags)
            require(entryNames.contains(mediaEntryName(meme.contentHash))) {
                "Media entry is missing"
            }
        }
        require(albums.map { AlbumNameRules.normalize(it.name) }.distinct().size == albums.size) {
            "Backup contains duplicate albums"
        }
        albums.forEach { album ->
            AlbumNameRules.validate(album.name)
            require(album.memeHashes.all(hashes::contains)) { "Album references unknown media" }
            require(album.memeHashes.distinct().size == album.memeHashes.size) {
                "Album contains duplicate media"
            }
        }
    }

    companion object {
        fun fromJson(root: JSONObject): LibraryBackupSnapshot {
            require(root.getString("format") == FORMAT) { "Unsupported backup format" }
            require(root.getInt("version") == FORMAT_VERSION) { "Unsupported backup version" }
            return LibraryBackupSnapshot(
                memes = root.getJSONArray("memes").jsonObjects().map(BackupMeme::fromJson),
                albums = root.getJSONArray("albums").jsonObjects().map(BackupAlbum::fromJson),
            )
        }
    }
}

internal data class BackupMeme(
    val contentHash: String,
    val fileName: String,
    val mediaType: String,
    val mimeType: String,
    val addedAtMillis: Long,
    val description: String,
    val tags: List<String>,
    val isFavorite: Boolean,
    val lastUsedAtMillis: Long?,
    val usageCount: Long,
    val storedFileName: String,
) {
    fun toJson(): JSONObject =
        JSONObject()
            .put("content_hash", contentHash)
            .put("file_name", fileName)
            .put("media_type", mediaType)
            .put("mime_type", mimeType)
            .put("added_at_ms", addedAtMillis)
            .put("description", description)
            .put("tags", JSONArray(tags))
            .put("is_favorite", isFavorite)
            .put("last_used_at_ms", lastUsedAtMillis ?: JSONObject.NULL)
            .put("usage_count", usageCount)
            .put("stored_file_name", storedFileName)

    companion object {
        fun fromJson(json: JSONObject): BackupMeme =
            BackupMeme(
                contentHash = json.getString("content_hash"),
                fileName = json.getString("file_name"),
                mediaType = json.getString("media_type"),
                mimeType = json.getString("mime_type"),
                addedAtMillis = json.getLong("added_at_ms"),
                description = json.getString("description"),
                tags = json.getJSONArray("tags").stringValues(),
                isFavorite = json.getBoolean("is_favorite"),
                lastUsedAtMillis = json.optLongOrNull("last_used_at_ms"),
                usageCount = json.getLong("usage_count"),
                storedFileName = json.getString("stored_file_name"),
            )
    }
}

internal data class BackupAlbum(
    val name: String,
    val createdAtMillis: Long,
    val memeHashes: List<String>,
) {
    fun toJson(): JSONObject =
        JSONObject()
            .put("name", name)
            .put("created_at_ms", createdAtMillis)
            .put("meme_hashes", JSONArray(memeHashes))

    companion object {
        fun fromJson(json: JSONObject): BackupAlbum =
            BackupAlbum(
                name = json.getString("name"),
                createdAtMillis = json.getLong("created_at_ms"),
                memeHashes = json.getJSONArray("meme_hashes").stringValues(),
            )
    }
}

private fun JSONArray.jsonObjects(): List<JSONObject> =
    List(length()) { index -> getJSONObject(index) }

private fun JSONArray.stringValues(): List<String> = List(length()) { index -> getString(index) }

private fun JSONObject.optLongOrNull(key: String): Long? = if (isNull(key)) null else getLong(key)

private fun extractMedia(zip: ZipFile, snapshot: LibraryBackupSnapshot, candidateDirectory: File) {
    check(candidateDirectory.mkdirs() || candidateDirectory.isDirectory) {
        "Cannot prepare media directory"
    }
    snapshot.memes.forEach { meme ->
        val entry =
            zip.getEntry(mediaEntryName(meme.contentHash))
                ?: error("Media entry is missing: ${meme.contentHash}")
        val target = File(candidateDirectory, meme.storedFileName)
        zip.getInputStream(entry).use { input ->
            target.outputStream().buffered().use { output -> input.copyTo(output) }
        }
        check(target.sha256() == meme.contentHash) { "Media hash mismatch: ${meme.contentHash}" }
    }
}

internal fun verifyBackup(zip: ZipFile) {
    for (meme in readSnapshot(zip).memes) {
        val entry = requireNotNull(zip.getEntry(mediaEntryName(meme.contentHash)))
        val hash = zip.getInputStream(entry).buffered().use { it.digestBytes().hex() }
        check(hash == meme.contentHash) { "Media hash mismatch" }
    }
}

private fun File.sha256(): String = inputStream().buffered().use { it.digestBytes().hex() }

internal fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

internal fun java.io.InputStream.digestBytes(): ByteArray {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        digest.update(buffer, 0, count)
    }
    return digest.digest()
}

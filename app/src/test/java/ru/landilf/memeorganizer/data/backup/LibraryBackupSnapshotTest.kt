package ru.landilf.memeorganizer.data.backup

import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LibraryBackupSnapshotTest {
    @get:Rule val folder = TemporaryFolder()

    // SHA-256 of the fixture payload "abc".
    private val hash = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private val meme =
        BackupMeme(
            hash,
            "Кот.png",
            "Image",
            "image/png",
            100,
            "Кот\nна окне",
            listOf("Окно", "Cat"),
            true,
            null,
            0,
            "old-file",
        )
    private val album = BackupAlbum("Мемы", 200, listOf(hash))
    private val snapshot = LibraryBackupSnapshot(listOf(meme), listOf(album))
    private val candidate
        get() = folder.root.resolve("candidate")

    private fun stage(
        manifest: JSONObject? = snapshot.toJson(),
        payload: String? = "abc",
    ): LibraryBackupSnapshot = archive(manifest, payload).use { stageBackup(it, candidate) }

    private fun archive(manifest: JSONObject?, payload: String?): ZipFile {
        val file = folder.newFile()
        ZipOutputStream(file.outputStream()).use { zip ->
            fun entry(name: String, text: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
            if (manifest != null) entry("manifest.json", manifest.toString())
            if (payload != null) entry("media/$hash", payload)
        }
        return ZipFile(file)
    }

    @Test
    fun verifiesRecoveryCandidatesWithoutExtractingMedia() {
        archive(snapshot.toJson(), "abc").use { verifyBackup(it) }
        assertThrows(IllegalStateException::class.java) {
            archive(snapshot.toJson(), "bad").use { verifyBackup(it) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            archive(snapshot.toJson(), null).use { verifyBackup(it) }
        }
        assertFalse(candidate.exists())
    }

    @Test
    fun restoresContentsAndAlbumLinksUnderFreshStorageName() {
        val restored = stage()
        val name = restored.memes.single().storedFileName
        assertNotEquals(meme.storedFileName, name)
        assertEquals(snapshot.copy(memes = listOf(meme.copy(storedFileName = name))), restored)
        assertEquals("abc", candidate.resolve(name).readText())
    }

    @Test
    fun preservesUsageCountersAndTimestampsBeyondIntRange() {
        val used = meme.copy(lastUsedAtMillis = 1700000000000L, usageCount = 3000000000L)
        val restored = stage(snapshot.copy(memes = listOf(used)).toJson()).memes.single()
        assertEquals(used, restored.copy(storedFileName = used.storedFileName))
    }

    @Test
    fun emptyLibraryNeedsNoMediaEntries() {
        val empty = LibraryBackupSnapshot(emptyList(), emptyList())
        assertEquals(empty, stage(empty.toJson(), null))
    }

    @Test
    fun rejectsMissingManifest() {
        assertThrows(IllegalStateException::class.java) { stage(manifest = null) }
        assertFalse(candidate.exists())
    }

    @Test
    fun rejectsUnknownFormatAndVersionBeforeExtraction() {
        for (root in
            listOf(snapshot.toJson().put("format", "other"), snapshot.toJson().put("version", 2))) {
            assertThrows(IllegalArgumentException::class.java) { stage(root) }
        }
        assertFalse(candidate.exists())
    }

    @Test
    fun rejectsMissingMediaBeforeExtraction() {
        assertThrows(IllegalArgumentException::class.java) { stage(payload = null) }
        assertFalse(candidate.exists())
    }

    @Test
    fun rejectsCorruptPayloadEvenWithCorrectEntryName() {
        assertThrows(IllegalStateException::class.java) { stage(payload = "abd") }
    }

    @Test
    fun rejectsUnsafeStorageNamesBeforeWritingFiles() {
        for (name in listOf("../outside", "/absolute", "a/b", "", "a".repeat(65))) {
            val invalid = snapshot.copy(memes = listOf(meme.copy(storedFileName = name)))
            assertThrows(IllegalArgumentException::class.java) { stage(invalid.toJson()) }
        }
        assertFalse(candidate.exists())
    }

    @Test
    fun rejectsDuplicateHashesAndStorageNamesIndependently() {
        val otherHash = "b".repeat(64)
        val entries = setOf("media/$hash", "media/$otherHash")
        for (second in
            listOf(meme.copy(storedFileName = "second"), meme.copy(contentHash = otherHash))) {
            assertThrows(IllegalArgumentException::class.java) {
                snapshot.copy(memes = listOf(meme, second)).validate(entries)
            }
        }
    }

    @Test
    fun rejectsUnknownOrRepeatedAlbumMembers() {
        for (members in listOf(listOf("b".repeat(64)), listOf(hash, hash))) {
            val invalid = snapshot.copy(albums = listOf(album.copy(memeHashes = members)))
            assertThrows(IllegalArgumentException::class.java) { stage(invalid.toJson()) }
        }
    }

    @Test
    fun rejectsAlbumsThatCollideAfterNormalization() {
        val invalid = snapshot.copy(albums = listOf(album, album.copy(name = " МЕМЫ ")))
        assertThrows(IllegalArgumentException::class.java) { stage(invalid.toJson()) }
    }

    @Test
    fun restoredMetadataMustMeetLibraryRules() {
        for (item in
            listOf(meme.copy(mediaType = "Unknown"), meme.copy(tags = listOf("Кот", " кот ")))) {
            val invalid = snapshot.copy(memes = listOf(item))
            assertThrows(IllegalArgumentException::class.java) { stage(invalid.toJson()) }
        }
    }
}

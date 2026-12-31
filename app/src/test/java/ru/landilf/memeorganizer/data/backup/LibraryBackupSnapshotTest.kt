package ru.landilf.memeorganizer.data.backup

import java.io.File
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

    @Test
    fun albumVisibilityIsOptionalAndChangesBackupRevision() {
        val original = album.toJson()
        assertFalse(original.has("hide_from_home"))
        assertEquals(album, BackupAlbum.fromJson(original))
        val hidden = album.copy(hideFromHome = true)
        assertEquals(hidden, BackupAlbum.fromJson(hidden.toJson()))
        assertNotEquals(snapshot.revision(), snapshot.copy(albums = listOf(hidden)).revision())
    }

    @Test
    fun revisionTracksLibraryButIgnoresUsageAndTimestamp() {
        val saved = snapshot.revision()
        fun revision(row: BackupMeme) = snapshot.copy(memes = listOf(row)).revision()
        assertEquals(saved, revision(meme.copy(lastUsedAtMillis = 42, usageCount = 3)))
        assertNotEquals(saved, revision(meme.copy(isFavorite = false)))
        assertNotEquals(saved, revision(meme.copy(description = "changed")))
        assertNotEquals(saved, revision(meme.copy(tags = emptyList())))
        assertNotEquals(saved, snapshot.copy(albums = listOf(album.copy(name = "new"))).revision())
        assertNotEquals(
            saved,
            snapshot.copy(albums = listOf(album.copy(memeHashes = emptyList()))).revision(),
        )
        assertNotEquals(
            saved,
            snapshot.copy(memes = listOf(meme, meme.copy(contentHash = "another"))).revision(),
        )
    }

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
    fun insufficientSpaceStopsRestoreBeforeExtraction() {
        val volume =
            object : File(folder.root.path) {
                override fun getUsableSpace() = 2L
            }
        val destination =
            object : File(candidate.path) {
                override fun getAbsoluteFile(): File = this

                override fun getParentFile(): File = volume
            }
        archive(snapshot.toJson(), "abc").use { zip ->
            assertThrows(IllegalArgumentException::class.java) { stageBackup(zip, destination) }
            assertFalse(candidate.exists())
            verifyBackup(zip)
        }
    }

    @Test
    fun interruptedExtractionCanBeRetriedFromTheSameArchive() {
        archive(snapshot.toJson(), "abc").use { zip ->
            var reads = 0
            assertThrows(java.io.IOException::class.java) {
                stageBackup(zip, candidate) {
                    if (++reads == 2) throw java.io.IOException("No space left on device")
                }
            }
            val retry = folder.root.resolve("retry")
            val restored = stageBackup(zip, retry)
            assertEquals("abc", retry.resolve(restored.memes.single().storedFileName).readText())
        }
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
    fun rejectsUnlistedMediaEvenWithAnEmptyManifest() {
        val empty = LibraryBackupSnapshot(emptyList(), emptyList())
        assertThrows(IllegalArgumentException::class.java) { stage(empty.toJson(), "abc") }
        assertThrows(IllegalArgumentException::class.java) {
            snapshot.validate(setOf("media/$hash", "media/other"))
        }
        assertFalse(candidate.exists())
    }

    @Test
    fun duplicateIsVerifiedButNeverExtracted() {
        archive(snapshot.toJson(), "abc").use { zip ->
            val result = stageBackup(zip, candidate, known = setOf(hash))
            assertEquals(emptyList<BackupMeme>(), result.memes)
            assertEquals(emptyList<BackupAlbum>(), result.albums)
            assertEquals(0, candidate.listFiles()!!.size)
        }
        assertThrows(IllegalStateException::class.java) {
            archive(snapshot.toJson(), "bad").use {
                stageBackup(it, candidate, known = setOf(hash))
            }
        }
    }

    @Test
    fun mergeKeepsOnlyLinksForNewFiles() {
        val other = meme.copy(contentHash = "b".repeat(64), storedFileName = "other")
        val incoming =
            LibraryBackupSnapshot(
                listOf(meme, other),
                listOf(album.copy(memeHashes = listOf(hash, other.contentHash))),
            )
        val additions = incoming.onlyMissing(setOf(hash))
        assertEquals(listOf(other), additions.memes)
        assertEquals(listOf(other.contentHash), additions.albums.single().memeHashes)
    }

    @Test
    fun stagingCreatesMissingParentBeforeEstimatingSpace() {
        val dir = folder.root.resolve("fresh/memes")
        archive(snapshot.toJson(), "abc").use { stageBackup(it, dir) }
        assertEquals("abc", dir.listFiles()!!.single().readText())
    }

    @Test
    fun largeDeletionPreservesOneExtraGeneration() {
        assertEquals(2, retention(1, 100, 50))
        assertEquals(1, retention(1, 100, 51))
        assertEquals(3, retention(3, 100, 1))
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

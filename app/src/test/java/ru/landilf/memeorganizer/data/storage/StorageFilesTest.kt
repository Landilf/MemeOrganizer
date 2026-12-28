package ru.landilf.memeorganizer.data.storage

import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StorageFilesTest {
    @get:Rule val folder = TemporaryFolder()

    private fun storage() =
        StorageFiles(
            folder.root.resolve("files"),
            folder.root.resolve("cache"),
            folder.root.resolve("db"),
            100000L,
        )

    private fun create(name: String, size: Int = 1): File =
        folder.root.resolve(name).apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(size))
        }

    @Test
    fun tablePayloadsDoNotInflateTotal() {
        create("files/memes/a", 5)
        create("db/main.db", 100)
        create("db/main.db-wal", 10)
        create("files/debug/events.jsonl", 3)
        create("cache/playback-video/a.mp4", 7)
        val report = storage().report(30, 8)
        assertEquals(125L, report.total)
        assertEquals(110L, report.bytes.getValue(StorageGroup.Database))
        assertEquals(11L, report.bytes.getValue(StorageGroup.Logs))
        assertEquals(30L, report.bytes.getValue(StorageGroup.Index))
    }

    @Test
    fun cleanupSkipsLiveFilesRecoveryAndUnknownNames() {
        val old = create("cache/library-backup-123.zip").apply { setLastModified(2000L) }
        create("cache/library-backup-456.zip")
        create("files/.restore-x/memes/a")
        create("files/memes/.delete-id-1")
        create("files/models/text/active")
        create("files/model-download/unknown.part")
        val partial = create("files/model-download/${"a".repeat(64)}.part")
        val thumbnail = create("files/thumbnails/a.webp")
        create("files/thumbnails/.a.webp.tmp")
        val allowed = StorageGroup.entries.flatMap { storage().candidates(it) }
        assertEquals(setOf(old, partial, thumbnail), allowed.toSet())
    }

    @Test
    fun linksCannotRedirectCleanupToOriginals() {
        val original = create("files/memes/original")
        val dir = folder.root.resolve("files/thumbnails").apply { mkdirs() }
        Files.createSymbolicLink(dir.resolve("link.webp").toPath(), original.toPath())
        assertTrue(storage().candidates(StorageGroup.Thumbnails).isEmpty())
    }
}

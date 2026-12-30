package ru.landilf.memeorganizer.data.storage

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.attribute.BasicFileAttributes

internal enum class StorageGroup {
    Media,
    Models,
    Database,
    Thumbnails,
    Playback,
    Downloads,
    Temporary,
    Index,
    Logs,
    SafetyCopy,
    Installers,
    Service,
    Other,
}

internal data class StorageEntry(val path: String, val bytes: Long)

internal data class CleanupFile(val file: File, val bytes: Long, val modified: Long, val key: Any?)

internal class StorageChanged : IllegalStateException()

internal data class StorageReport(
    val bytes: Map<StorageGroup, Long>,
    val total: Long,
    val available: Long,
    val otherFiles: List<StorageEntry>,
    val cleanupFiles: Map<StorageGroup, List<CleanupFile>>,
)

/** Only explicitly recognized files are eligible for cleanup. Never follow links or touch restore journals. */
internal class StorageFiles(
    private val files: File,
    private val cache: File,
    private val databases: File,
    private val startedAt: Long,
) {
    private val archive = Regex("library-backup-.*\\.zip")
    private val part = Regex("[a-fA-F0-9]{64}\\.part")

    private val journals =
        setOf(".library-restore.json", ".library-restore-mirror.json", ".pending-merge")

    private fun group(file: File): StorageGroup {
        val parent = file.parentFile
        val name = file.name
        val old = file.lastModified() in 1 until startedAt
        return when {
            parent == File(files, "memes") -> StorageGroup.Media
            file.toPath().startsWith(File(files, "models").toPath()) -> StorageGroup.Models
            parent == databases -> StorageGroup.Database
            parent == File(files, "thumbnails") && name.endsWith(".webp") -> StorageGroup.Thumbnails
            parent == File(cache, "playback-video") && name.endsWith(".mp4") ->
                StorageGroup.Playback
            parent == File(files, "model-download") && part.matches(name) -> StorageGroup.Downloads
            old && parent == cache && archive.matches(name) -> StorageGroup.Temporary
            old &&
                parent == File(cache, "playback-video") &&
                name.startsWith("video-") &&
                name.endsWith(".tmp") -> StorageGroup.Temporary
            file == File(files, "debug/events.jsonl") ||
                file == File(files, "debug/events.onl") ||
                file == File(files, "logging/health.json") -> StorageGroup.Logs
            file == File(files, "before-restore.zip") -> StorageGroup.SafetyCopy
            parent == File(cache, "app_update") &&
                (name == "MemeOrganizer.apk" || name == "download.tmp") -> StorageGroup.Installers
            parent == File(files, "datastore") || (parent == files && name in journals) ->
                StorageGroup.Service
            else -> StorageGroup.Other
        }
    }

    private fun entries(root: File) =
        root
            .walkTopDown()
            .onEnter { !Files.isSymbolicLink(it.toPath()) }
            .onFail { _, error -> throw error }
            .filter { it.isFile && !Files.isSymbolicLink(it.toPath()) }

    fun candidates(target: StorageGroup): List<File> {
        val roots =
            when (target) {
                StorageGroup.Thumbnails -> listOf(File(files, "thumbnails"))
                StorageGroup.Downloads -> listOf(File(files, "model-download"))
                StorageGroup.Playback -> listOf(File(cache, "playback-video"))
                StorageGroup.Temporary -> listOf(cache)
                else -> return emptyList()
            }
        return roots.flatMap { entries(it).filter { file -> group(file) == target }.toList() }
    }

    private fun snapshot(file: File): CleanupFile {
        val attrs =
            Files.readAttributes(
                file.toPath(),
                BasicFileAttributes::class.java,
                LinkOption.NOFOLLOW_LINKS,
            )
        check(attrs.isRegularFile)
        return CleanupFile(file, attrs.size(), attrs.lastModifiedTime().toMillis(), attrs.fileKey())
    }

    // The owning operation lock must be held. Never delete a replacement from a newer restore.
    fun clearConfirmed(group: StorageGroup, report: StorageReport) {
        require(group == StorageGroup.SafetyCopy || group == StorageGroup.Installers)
        val confirmed = report.cleanupFiles.getValue(group)
        for (item in confirmed) {
            val file = item.file
            if (
                group(file) != group ||
                    Files.isSymbolicLink(file.parentFile!!.toPath()) ||
                    !file.exists() ||
                    snapshot(file) != item
            ) throw StorageChanged()
        }
        confirmed.forEach { Files.delete(it.file.toPath()) }
    }

    fun report(indexBytes: Long, logBytes: Long): StorageReport {
        val sizes = StorageGroup.entries.associateWith { 0L }.toMutableMap()
        val other = mutableListOf<StorageEntry>()
        val cleanup = mutableMapOf<StorageGroup, MutableList<CleanupFile>>()
        for (root in listOf(files, cache, databases)) {
            for (file in entries(root)) {
                val key = group(file)
                val bytes =
                    if (key == StorageGroup.SafetyCopy || key == StorageGroup.Installers) {
                        val item = snapshot(file)
                        cleanup.getOrPut(key) { mutableListOf() }.add(item)
                        item.bytes
                    } else file.length()
                if (key == StorageGroup.Other) {
                    other.add(StorageEntry("${root.name}/${file.relativeTo(root).path}", bytes))
                }
                sizes[key] = sizes.getValue(key) + bytes
            }
        }
        // Table payloads are already included in the physical database size.
        val total = sizes.values.sum()
        sizes[StorageGroup.Index] = indexBytes
        sizes[StorageGroup.Logs] = sizes.getValue(StorageGroup.Logs) + logBytes
        other.sortWith(compareByDescending<StorageEntry> { it.bytes }.thenBy { it.path })
        return StorageReport(sizes, total, files.usableSpace, other, cleanup)
    }
}

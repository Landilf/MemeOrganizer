package ru.landilf.memeorganizer.data.storage

import java.io.File
import java.nio.file.Files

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
    Other,
}

internal data class StorageReport(
    val bytes: Map<StorageGroup, Long>,
    val total: Long,
    val available: Long,
)

/** Only disposable, known file names are eligible. Never follow links or touch restore journals. */
internal class StorageFiles(
    private val files: File,
    private val cache: File,
    private val databases: File,
    private val startedAt: Long,
) {
    private val archive = Regex("library-backup-.*\\.zip")
    private val part = Regex("[a-fA-F0-9]{64}\\.part")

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

    fun report(indexBytes: Long, logBytes: Long): StorageReport {
        val sizes = StorageGroup.entries.associateWith { 0L }.toMutableMap()
        for (root in listOf(files, cache, databases)) {
            for (file in entries(root)) {
                val key = group(file)
                sizes[key] = sizes.getValue(key) + file.length()
            }
        }
        // Table payloads are already included in the physical database size.
        val total = sizes.values.sum()
        sizes[StorageGroup.Index] = indexBytes
        sizes[StorageGroup.Logs] = sizes.getValue(StorageGroup.Logs) + logBytes
        return StorageReport(sizes, total, files.usableSpace)
    }
}

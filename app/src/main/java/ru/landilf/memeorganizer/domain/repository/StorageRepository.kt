package ru.landilf.memeorganizer.domain.repository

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

internal class StorageChanged : IllegalStateException()

internal class IndexingInProgress : IllegalStateException()

internal class DownloadInProgress : IllegalStateException()

internal interface StorageReport {
    val bytes: Map<StorageGroup, Long>
    val total: Long
    val available: Long
    val otherFiles: List<StorageEntry>
}

internal interface StorageRepository {
    suspend fun report(): StorageReport

    suspend fun clear(group: StorageGroup, report: StorageReport)
}

package ru.landilf.memeorganizer.domain.model.importing

internal data class MediaItem(
    val uri: String,
    val name: String,
    val type: String,
    val bytes: Long,
    val time: Long,
    val album: String = "",
    val folder: String = "",
    val hash: String? = null,
    val trashId: Long? = null,
    val albumSize: Int = 0,
)

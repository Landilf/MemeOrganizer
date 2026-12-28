package ru.landilf.memeorganizer.domain.repository

import ru.landilf.memeorganizer.domain.model.importing.MediaItem

internal interface DeviceMediaRepository {
    suspend fun browse(
        album: String? = null,
        albumsOnly: Boolean = false,
        scan: Boolean = false,
        page: suspend (List<MediaItem>, Boolean, Int) -> Unit,
    )
}

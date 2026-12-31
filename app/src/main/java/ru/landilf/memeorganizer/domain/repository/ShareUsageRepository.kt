package ru.landilf.memeorganizer.domain.repository

import ru.landilf.memeorganizer.domain.model.meme.MemeMediaType

data class SharePreferences(
    val visibility: Map<String, Boolean>,
    val counts: Map<String, Long>,
    val fileTypes: Map<String, Set<MemeMediaType>>,
)

interface ShareUsageRepository {
    suspend fun preferences(): SharePreferences

    suspend fun saveFileTypes(packageName: String, types: Set<MemeMediaType>)

    suspend fun setActionVisible(action: String, visible: Boolean)

    suspend fun record(packageName: String)
}

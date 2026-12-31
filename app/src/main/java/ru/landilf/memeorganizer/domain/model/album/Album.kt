package ru.landilf.memeorganizer.domain.model.album

import java.time.Instant
import java.util.Locale

data class Album(
    val id: Long,
    val name: String,
    val createdAt: Instant,
    val coverMemeId: Long? = null,
    val itemCount: Int = 0,
    val hideFromHome: Boolean = false,
)

object AlbumNameRules {
    fun normalize(name: String): String = name.trim().lowercase(Locale.ROOT)

    fun validate(name: String) {
        require(name.isNotBlank())
    }
}

package ru.landilf.memeorganizer.fixtures

import java.time.Instant
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.model.meme.MemeMediaType

internal fun imageMeme(id: Long = 1L, fileName: String = "meme.png") =
    Meme(id, fileName, MemeMediaType.Image, "image/png", Instant.EPOCH, "hash", "file")

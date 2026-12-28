package ru.landilf.memeorganizer.fixtures

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import ru.landilf.memeorganizer.data.storage.database.AppDatabase
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeEntity

internal fun testDatabase(context: Context = ApplicationProvider.getApplicationContext()) =
    Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()

internal suspend fun withTestDatabase(block: suspend (AppDatabase) -> Unit) {
    val database = testDatabase()
    try {
        block(database)
    } finally {
        database.close()
    }
}

internal fun imageEntity(
    fileName: String = "cat",
    contentHash: String = "hash",
    storedFileName: String = "cat",
    addedAtMillis: Long = 1,
    description: String = "",
) =
    MemeEntity(
        fileName = fileName,
        mediaType = "Image",
        mimeType = "image/png",
        addedAtMillis = addedAtMillis,
        contentHash = contentHash,
        storedFileName = storedFileName,
        description = description,
    )

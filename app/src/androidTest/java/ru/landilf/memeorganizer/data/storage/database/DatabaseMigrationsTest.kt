package ru.landilf.memeorganizer.data.storage.database

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import ru.landilf.memeorganizer.data.storage.entities.meme.MemeEntity
import ru.landilf.memeorganizer.data.storage.mappers.meme.MemeStorageMapper

@RunWith(AndroidJUnit4::class)
class DatabaseMigrationsTest {
    private lateinit var context: Context
    private lateinit var databaseName: String
    private val helper =
        MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        databaseName = "migration_${UUID.randomUUID()}.db"
    }

    @After
    fun tearDown() {
        context.deleteDatabase(databaseName)
    }

    @Test
    fun migration17KeepsExistingAlbumsVisible() {
        helper.createDatabase(databaseName, 16).use { db ->
            db.execSQL(
                "INSERT INTO albums (name, normalizedName, createdAtMillis) VALUES ('A', 'a', 1)"
            )
        }
        helper
            .runMigrationsAndValidate(databaseName, 17, true, DatabaseMigrations.MIGRATION_16_17)
            .use { db ->
                db.query("SELECT name, hideFromHome FROM albums").use {
                    assertTrue(it.moveToFirst())
                    assertEquals("A", it.getString(0))
                    assertEquals(0, it.getInt(1))
                }
            }
    }

    @Test
    fun migration16KeepsExistingMediaActive() {
        helper.createDatabase(databaseName, 15).use { db ->
            db.execSQL(
                "INSERT INTO memes (fileName, mediaType, mimeType, addedAtMillis, contentHash, storedFileName) VALUES ('a', 'Image', 'image/png', 1, 'hash', 'file')"
            )
        }
        helper
            .runMigrationsAndValidate(databaseName, 16, true, DatabaseMigrations.MIGRATION_15_16)
            .use { db ->
                db.query("SELECT storedFileName, trashedAtMillis FROM memes").use {
                    assertTrue(it.moveToFirst())
                    assertEquals("file", it.getString(0))
                    assertTrue(it.isNull(1))
                }
            }
    }

    @Test
    fun migratesExistingMemesAndPreservesFileReferences() = runBlocking {
        val fileName = "migration-${UUID.randomUUID()}"
        val directory = File(context.filesDir, "memes").apply { mkdirs() }
        val file = File(directory, fileName).apply { writeBytes(byteArrayOf(1, 2, 3)) }
        try {
            helper.createDatabase(databaseName, 1).apply {
                execSQL(
                    "INSERT INTO memes (id, fileName, mediaType, mimeType, addedAtMillis, contentHash, storedFileName) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    arrayOf<Any>(
                        "uuid-old",
                        "photo.png",
                        "Image",
                        "image/png",
                        123L,
                        "hash-a",
                        fileName,
                    ),
                )
                execSQL(
                    "INSERT INTO memes (id, fileName, mediaType, mimeType, addedAtMillis, contentHash, storedFileName) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    arrayOf<Any>(
                        "uuid-video",
                        "video.mp4",
                        "Video",
                        "video/mp4",
                        456L,
                        "hash-b",
                        "video-file",
                    ),
                )
                close()
            }
            helper
                .runMigrationsAndValidate(databaseName, 2, true, DatabaseMigrations.MIGRATION_1_2)
                .close()
            val database =
                Room.databaseBuilder(context, AppDatabase::class.java, databaseName)
                    .addMigrations(
                        DatabaseMigrations.MIGRATION_1_2,
                        DatabaseMigrations.MIGRATION_2_3,
                        DatabaseMigrations.MIGRATION_3_4,
                        DatabaseMigrations.MIGRATION_4_5,
                        DatabaseMigrations.MIGRATION_5_6,
                        DatabaseMigrations.MIGRATION_6_7,
                        DatabaseMigrations.MIGRATION_7_8,
                        DatabaseMigrations.MIGRATION_8_9,
                        DatabaseMigrations.MIGRATION_9_10,
                        DatabaseMigrations.MIGRATION_10_11,
                        DatabaseMigrations.MIGRATION_11_12,
                        DatabaseMigrations.MIGRATION_12_13,
                        DatabaseMigrations.MIGRATION_13_14,
                        DatabaseMigrations.MIGRATION_14_15,
                        DatabaseMigrations.MIGRATION_15_16,
                        DatabaseMigrations.MIGRATION_16_17,
                    )
                    .build()
            try {
                val memes = database.memeDao().observeMemes().first().map { it.meme }
                assertEquals(2, memes.size)
                assertEquals(listOf("hash-b", "hash-a"), memes.map { it.contentHash })
                val photo = memes.single { it.contentHash == "hash-a" }
                assertTrue(photo.id > 0)
                assertNotEquals(photo.id, memes.first().id)
                assertEquals("photo.png", photo.fileName)
                assertEquals("Image", photo.mediaType)
                assertEquals("image/png", photo.mimeType)
                assertEquals(123L, photo.addedAtMillis)
                assertEquals(fileName, MemeStorageMapper().toDomain(photo).storedFileName)
                assertTrue(
                    File(directory, photo.storedFileName)
                        .readBytes()
                        .contentEquals(byteArrayOf(1, 2, 3))
                )

                val newId =
                    database
                        .memeDao()
                        .insert(
                            MemeEntity(
                                fileName = "new.png",
                                mediaType = "Image",
                                mimeType = "image/png",
                                addedAtMillis = 789,
                                contentHash = "hash-c",
                                storedFileName = "new-file",
                            )
                        )
                assertTrue(newId > memes.maxOf { it.id })
                assertEquals(-1L, database.memeDao().insert(photo.copy(id = 0)))
            } finally {
                database.close()
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun migratesEmptyDatabase() {
        helper.createDatabase(databaseName, 1).close()
        helper
            .runMigrationsAndValidate(databaseName, 2, true, DatabaseMigrations.MIGRATION_1_2)
            .use { database ->
                database.query("SELECT COUNT(*) FROM memes").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(0, cursor.getInt(0))
                }
            }
    }

    @Test
    fun migratesVersion2AndKeepsExistingMeme() {
        helper.createDatabase(databaseName, 2).apply {
            execSQL(
                "INSERT INTO memes (id, fileName, mediaType, mimeType, addedAtMillis, contentHash, storedFileName) VALUES (7, 'cat.png', 'Image', 'image/png', 123, 'hash', 'stored')"
            )
            close()
        }
        helper
            .runMigrationsAndValidate(databaseName, 3, true, DatabaseMigrations.MIGRATION_2_3)
            .use { database ->
                database
                    .query(
                        "SELECT id, fileName, contentHash, storedFileName, description FROM memes"
                    )
                    .use { cursor ->
                        assertTrue(cursor.moveToFirst())
                        assertEquals(7L, cursor.getLong(0))
                        assertEquals("cat.png", cursor.getString(1))
                        assertEquals("hash", cursor.getString(2))
                        assertEquals("stored", cursor.getString(3))
                        assertEquals("", cursor.getString(4))
                    }
                database.query("SELECT COUNT(*) FROM tags").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(0, cursor.getInt(0))
                }
            }
    }

    @Test
    fun migratesVersion3AndKeepsUserData() {
        helper.createDatabase(databaseName, 3).apply {
            execSQL(
                "INSERT INTO memes (id, fileName, mediaType, mimeType, addedAtMillis, contentHash, storedFileName, description) VALUES (5, 'cat.png', 'Image', 'image/png', 123, 'hash', 'stored', 'кот в капюшоне')"
            )
            close()
        }
        helper
            .runMigrationsAndValidate(databaseName, 4, true, DatabaseMigrations.MIGRATION_3_4)
            .use { database ->
                database.query("SELECT description FROM memes WHERE id = 5").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("кот в капюшоне", cursor.getString(0))
                }
                database.query("SELECT COUNT(*) FROM text_embeddings").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(0, cursor.getInt(0))
                }
            }
    }

    @Test
    fun migratesVersion4AndCreatesLightLogStorage() {
        helper.createDatabase(databaseName, 4).apply {
            execSQL(
                "INSERT INTO memes (id, fileName, mediaType, mimeType, addedAtMillis, contentHash, storedFileName, description) VALUES (9, 'cat.png', 'Image', 'image/png', 123, 'hash', 'stored', 'кот')"
            )
            close()
        }
        helper
            .runMigrationsAndValidate(databaseName, 5, true, DatabaseMigrations.MIGRATION_4_5)
            .use { database ->
                database.query("SELECT COUNT(*) FROM light_log_events").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(0, cursor.getInt(0))
                }
                database.query("SELECT description FROM memes WHERE id = 9").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("кот", cursor.getString(0))
                }
            }
    }

    @Test
    fun migratesVersion5AndKeepsFavoriteDisabled() {
        helper.createDatabase(databaseName, 5).apply {
            execSQL(
                "INSERT INTO memes (id, fileName, mediaType, mimeType, addedAtMillis, contentHash, storedFileName, description) VALUES (10, 'cat.png', 'Image', 'image/png', 123, 'hash', 'stored', 'кот')"
            )
            close()
        }
        helper
            .runMigrationsAndValidate(databaseName, 6, true, DatabaseMigrations.MIGRATION_5_6)
            .use { database ->
                database.query("SELECT isFavorite FROM memes WHERE id = 10").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(0, cursor.getInt(0))
                }
            }
    }

    @Test
    fun migratesVersion6AndCreatesAlbumStorage() {
        helper.createDatabase(databaseName, 6).close()
        helper
            .runMigrationsAndValidate(databaseName, 7, true, DatabaseMigrations.MIGRATION_6_7)
            .use { database ->
                database.execSQL(
                    "INSERT INTO albums (name, normalizedName, createdAtMillis) VALUES ('Коты', 'коты', 123)"
                )
                database.query("SELECT name FROM albums").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("Коты", cursor.getString(0))
                }
            }
    }

    @Test
    fun migratesVersion7AndCreatesAlbumMemeStorage() {
        helper.createDatabase(databaseName, 6).close()
        helper
            .runMigrationsAndValidate(databaseName, 7, true, DatabaseMigrations.MIGRATION_6_7)
            .use { database ->
                database.execSQL(
                    "INSERT INTO memes (id, fileName, mediaType, mimeType, addedAtMillis, contentHash, storedFileName, description, isFavorite) VALUES (11, 'cat.png', 'Image', 'image/png', 123, 'hash', 'stored', '', 0)"
                )
                database.execSQL(
                    "INSERT INTO albums (id, name, normalizedName, createdAtMillis) VALUES (1, 'Коты', 'коты', 123)"
                )
            }
        helper
            .runMigrationsAndValidate(databaseName, 8, true, DatabaseMigrations.MIGRATION_7_8)
            .use { database ->
                database.execSQL("INSERT INTO album_memes (albumId, memeId) VALUES (1, 11)")
                database.query("SELECT albumId, memeId FROM album_memes").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(1L, cursor.getLong(0))
                    assertEquals(11L, cursor.getLong(1))
                }
            }
    }

    @Test
    fun migratesVersion8AndInitializesUsageData() {
        helper.createDatabase(databaseName, 8).apply {
            execSQL(
                "INSERT INTO memes (id, fileName, mediaType, mimeType, addedAtMillis, contentHash, storedFileName, description, isFavorite) VALUES (12, 'cat.png', 'Image', 'image/png', 123, 'hash', 'stored', '', 0)"
            )
            close()
        }
        helper
            .runMigrationsAndValidate(databaseName, 9, true, DatabaseMigrations.MIGRATION_8_9)
            .use { database ->
                database
                    .query("SELECT lastUsedAtMillis, usageCount FROM memes WHERE id = 12")
                    .use { cursor ->
                        assertTrue(cursor.moveToFirst())
                        assertTrue(cursor.isNull(0))
                        assertEquals(0L, cursor.getLong(1))
                    }
            }
    }

    @Test
    fun migratesVersion11AndCreatesIndexingRunStorage() {
        helper.createDatabase(databaseName, 11).close()
        helper
            .runMigrationsAndValidate(databaseName, 12, true, DatabaseMigrations.MIGRATION_11_12)
            .use { database ->
                database.query("PRAGMA table_info(media_indexing)").use { cursor ->
                    val names = buildSet { while (cursor.moveToNext()) add(cursor.getString(1)) }
                    assertTrue("runId" in names)
                    assertTrue("processingStartedAtMillis" in names)
                }
                database.query("SELECT COUNT(*) FROM media_indexing_runs").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(0, cursor.getInt(0))
                }
            }
    }

    @Test
    fun migratesVersion12AndAddsPauseAccountingToIndexingRuns() {
        helper.createDatabase(databaseName, 12).close()
        helper
            .runMigrationsAndValidate(databaseName, 13, true, DatabaseMigrations.MIGRATION_12_13)
            .use { database ->
                database.query("PRAGMA table_info(media_indexing_runs)").use { cursor ->
                    val names = buildSet { while (cursor.moveToNext()) add(cursor.getString(1)) }
                    assertTrue("pausedAtMillis" in names)
                    assertTrue("totalPausedDurationMillis" in names)
                }
            }
    }

    @Test
    fun migratesVersion13AndAddsCancellationToIndexingRuns() {
        helper.createDatabase(databaseName, 13).close()
        helper
            .runMigrationsAndValidate(databaseName, 14, true, DatabaseMigrations.MIGRATION_13_14)
            .use { database ->
                database.query("PRAGMA table_info(media_indexing_runs)").use { cursor ->
                    val names = buildSet { while (cursor.moveToNext()) add(cursor.getString(1)) }
                    assertTrue("cancelledAtMillis" in names)
                }
            }
    }

    @Test
    fun migratesVersion14AndPreservesIndexingWithUnknownModelVersion() {
        helper.createDatabase(databaseName, 14).apply {
            execSQL(
                "INSERT INTO memes (id, fileName, mediaType, mimeType, addedAtMillis, contentHash, storedFileName, description, isFavorite, usageCount) VALUES (1, 'a', 'Image', 'image/png', 1, 'hash', 'file', '', 0, 0)"
            )
            execSQL(
                "INSERT INTO media_indexing (memeId, status, attemptCount, updatedAtMillis) VALUES (1, 'partial', 0, 1)"
            )
            execSQL(
                "INSERT INTO memes (id, fileName, mediaType, mimeType, addedAtMillis, contentHash, storedFileName, description, isFavorite, usageCount) VALUES (2, 'b', 'Image', 'image/png', 2, 'hash2', 'file2', 'keep', 1, 3)"
            )
            execSQL(
                "INSERT INTO media_indexing_runs (id, startedAtMillis, totalCount, completedCount, failedCount, totalDurationMillis, totalPausedDurationMillis) VALUES (7, 1, 1, 0, 0, 0, 0)"
            )
            execSQL(
                "INSERT INTO media_indexing (memeId, status, attemptCount, lastError, updatedAtMillis, runId, processingStartedAtMillis) VALUES (2, 'running', 2, 'previous error', 5, 7, 5)"
            )
            close()
        }
        helper
            .runMigrationsAndValidate(databaseName, 15, true, DatabaseMigrations.MIGRATION_14_15)
            .use { database ->
                database
                    .query("SELECT status, modelReleaseTag FROM media_indexing WHERE memeId = 1")
                    .use { cursor ->
                        assertTrue(cursor.moveToFirst())
                        assertEquals("partial", cursor.getString(0))
                        assertTrue(cursor.isNull(1))
                    }
                database
                    .query(
                        "SELECT status, attemptCount, lastError, runId, processingStartedAtMillis, modelReleaseTag FROM media_indexing WHERE memeId = 2"
                    )
                    .use { cursor ->
                        assertTrue(cursor.moveToFirst())
                        assertEquals("running", cursor.getString(0))
                        assertEquals(2, cursor.getInt(1))
                        assertEquals("previous error", cursor.getString(2))
                        assertEquals(7L, cursor.getLong(3))
                        assertEquals(5L, cursor.getLong(4))
                        assertTrue(cursor.isNull(5))
                    }
                database
                    .query("SELECT description, isFavorite, usageCount FROM memes WHERE id = 2")
                    .use { cursor ->
                        assertTrue(cursor.moveToFirst())
                        assertEquals("keep", cursor.getString(0))
                        assertEquals(1, cursor.getInt(1))
                        assertEquals(3L, cursor.getLong(2))
                    }
            }
    }
}

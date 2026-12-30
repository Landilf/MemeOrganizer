package ru.landilf.memeorganizer.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton
import ru.landilf.memeorganizer.data.backup.LibraryMergeRecovery
import ru.landilf.memeorganizer.data.backup.LibraryRestoreRecovery
import ru.landilf.memeorganizer.data.storage.dao.AlbumDao
import ru.landilf.memeorganizer.data.storage.dao.ExtractedTextChunkDao
import ru.landilf.memeorganizer.data.storage.dao.LightLogDao
import ru.landilf.memeorganizer.data.storage.dao.MediaIndexingDao
import ru.landilf.memeorganizer.data.storage.dao.MediaIndexingRunDao
import ru.landilf.memeorganizer.data.storage.dao.MemeDao
import ru.landilf.memeorganizer.data.storage.dao.TagDao
import ru.landilf.memeorganizer.data.storage.dao.TextEmbeddingDao
import ru.landilf.memeorganizer.data.storage.database.AppDatabase
import ru.landilf.memeorganizer.data.storage.database.DatabaseMigrations

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "meme_organizer.db")
            .addCallback(
                object : RoomDatabase.Callback() {
                    override fun onOpen(db: SupportSQLiteDatabase) {
                        super.onOpen(db)
                        LibraryRestoreRecovery(context).recover(db)
                        recoverDeletions(File(context.filesDir, "memes"), db)
                        LibraryMergeRecovery(context.filesDir).tryCleanup(db)
                        repairIndexingRuns(db, System.currentTimeMillis())
                    }
                }
            )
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

    @Provides fun provideMemeDao(database: AppDatabase): MemeDao = database.memeDao()

    @Provides
    fun provideTextEmbeddingDao(database: AppDatabase): TextEmbeddingDao =
        database.textEmbeddingDao()

    @Provides
    fun provideExtractedTextChunkDao(database: AppDatabase): ExtractedTextChunkDao =
        database.extractedTextChunkDao()

    @Provides
    fun provideMediaIndexingDao(database: AppDatabase): MediaIndexingDao =
        database.mediaIndexingDao()

    @Provides
    fun provideMediaIndexingRunDao(database: AppDatabase): MediaIndexingRunDao =
        database.mediaIndexingRunDao()

    @Provides fun provideLightLogDao(database: AppDatabase): LightLogDao = database.lightLogDao()

    @Provides fun provideAlbumDao(database: AppDatabase): AlbumDao = database.albumDao()

    @Provides fun provideTagDao(database: AppDatabase): TagDao = database.tagDao()
}

/** Older replacements could leave a run waiting for items now owned by another run. */
internal fun repairIndexingRuns(db: SupportSQLiteDatabase, now: Long) {
    db.execSQL(
        """
        UPDATE media_indexing_runs
        SET totalCount = completedCount + failedCount + (
            SELECT COUNT(*) FROM media_indexing
            WHERE runId = media_indexing_runs.id AND status IN ('pending', 'running')
        )
        WHERE finishedAtMillis IS NULL
        """
    )
    db.execSQL(
        """
        UPDATE media_indexing_runs
        SET finishedAtMillis = ?, pausedAtMillis = NULL,
            totalPausedDurationMillis = totalPausedDurationMillis + COALESCE(? - pausedAtMillis, 0)
        WHERE finishedAtMillis IS NULL AND totalCount = completedCount + failedCount
        """,
        arrayOf(now, now),
    )
}

internal fun recoverDeletions(directory: File, db: SupportSQLiteDatabase) {
    val pending = directory.listFiles { _, name -> name.startsWith(".delete-id-") } ?: return
    for (file in pending) {
        val id = file.name.removePrefix(".delete-id-").toLongOrNull() ?: continue
        val name =
            db.query("SELECT storedFileName FROM memes WHERE id = ?", arrayOf(id)).use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        if (name == null) {
            if (!file.delete()) android.util.Log.w("MediaRecovery", "Pending cleanup deferred")
        } else {
            val original = File(directory, name)
            check(!original.exists() && file.renameTo(original)) { "Cannot undo media deletion" }
        }
    }
}

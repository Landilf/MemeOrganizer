package ru.landilf.memeorganizer.data.storage.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import ru.landilf.memeorganizer.data.storage.entities.search.MediaIndexingEntity

data class EstimateQueueRow(
    val id: Long,
    val mimeType: String,
    val storedFileName: String,
    val runId: Long,
    val processingStartedAtMillis: Long?,
)

private const val SCHEDULED_WORK =
    "EXISTS(SELECT 1 FROM media_indexing WHERE status = 'running' OR (status = 'pending' AND runId IS NOT NULL))"

@Dao
interface MediaIndexingDao {
    @Query("SELECT $SCHEDULED_WORK") suspend fun hasScheduledWork(): Boolean

    @Query(
        """
        SELECT CASE WHEN $SCHEDULED_WORK THEN 0 ELSE EXISTS(
            SELECT 1 FROM memes m
            LEFT JOIN media_indexing i ON i.memeId = m.id
            WHERE m.trashedAtMillis IS NULL AND (i.memeId IS NULL OR i.status IN ('pending', 'failed'))
        ) END
        """
    )
    fun observeNeedsProcessing(): Flow<Boolean>

    @Query("DELETE FROM media_indexing") suspend fun clearStatuses()

    @Query(
        """
        SELECT m.id, m.mimeType, m.storedFileName, i.runId, i.processingStartedAtMillis
        FROM media_indexing i JOIN memes m ON m.id = i.memeId
        JOIN media_indexing_runs r ON r.id = i.runId
        WHERE r.finishedAtMillis IS NULL AND i.status IN ('pending', 'running')
        ORDER BY i.updatedAtMillis, m.id
    """
    )
    fun observeEstimateQueue(): Flow<List<EstimateQueueRow>>

    @Query(
        "SELECT * FROM media_indexing WHERE memeId IN (SELECT id FROM memes WHERE trashedAtMillis IS NULL)"
    )
    fun observeAll(): Flow<List<MediaIndexingEntity>>

    @Query("SELECT * FROM media_indexing WHERE memeId = :memeId")
    suspend fun getByMemeId(memeId: Long): MediaIndexingEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(entity: MediaIndexingEntity)

    @Query(
        "SELECT memeId FROM media_indexing WHERE status = :status AND memeId IN (SELECT id FROM memes WHERE trashedAtMillis IS NULL) ORDER BY updatedAtMillis ASC"
    )
    suspend fun getMemeIdsByStatus(status: String): List<Long>

    @Query(
        "SELECT * FROM media_indexing WHERE status = :status AND memeId IN (SELECT id FROM memes WHERE trashedAtMillis IS NULL) ORDER BY updatedAtMillis ASC"
    )
    suspend fun getByStatus(status: String): List<MediaIndexingEntity>

    @Query(
        """
        UPDATE media_indexing
        SET status = :pendingStatus,
            lastError = :reason,
            processingStartedAtMillis = NULL,
            updatedAtMillis = :updatedAtMillis
        WHERE status = :runningStatus
        """
    )
    suspend fun moveRunningToPending(
        runningStatus: String,
        pendingStatus: String,
        reason: String,
        updatedAtMillis: Long,
    )

    @Query(
        """
        UPDATE media_indexing
        SET status = :pendingStatus,
            lastError = :reason,
            runId = NULL,
            processingStartedAtMillis = NULL,
            updatedAtMillis = :updatedAtMillis
        WHERE status IN (:pendingStatus, :runningStatus) AND runId IN (
            SELECT id FROM media_indexing_runs WHERE finishedAtMillis IS NULL
        )
        """
    )
    suspend fun cancelActiveRuns(
        pendingStatus: String,
        runningStatus: String,
        reason: String,
        updatedAtMillis: Long,
    )

    @Query(
        "UPDATE media_indexing SET status = :running, modelReleaseTag = NULL, lastError = NULL, updatedAtMillis = :at, processingStartedAtMillis = :at WHERE memeId = :id AND runId = :runId AND status = :pending"
    )
    suspend fun startIfPending(
        id: Long,
        runId: Long,
        pending: String,
        running: String,
        at: Long,
    ): Int

    @Query(
        "UPDATE media_indexing SET status = :pending, processingStartedAtMillis = NULL, updatedAtMillis = :at WHERE memeId = :id AND runId = :runId AND status = :running AND processingStartedAtMillis = :startedAt AND runId IN (SELECT id FROM media_indexing_runs WHERE finishedAtMillis IS NULL)"
    )
    suspend fun resetInterruptedAttempt(
        id: Long,
        runId: Long,
        running: String,
        pending: String,
        startedAt: Long,
        at: Long,
    ): Int

    @Query(
        "UPDATE media_indexing SET status = :status, attemptCount = :attempts, lastError = :error, updatedAtMillis = :at, processingStartedAtMillis = NULL, modelReleaseTag = COALESCE(:modelReleaseTag, modelReleaseTag) WHERE memeId = :id AND runId = :runId AND status = :running"
    )
    suspend fun finishIfRunning(
        id: Long,
        runId: Long,
        running: String,
        status: String,
        attempts: Int,
        error: String?,
        at: Long,
        modelReleaseTag: String? = null,
    ): Int

    @Query("DELETE FROM media_indexing WHERE memeId = :memeId")
    suspend fun deleteByMemeId(memeId: Long)
}

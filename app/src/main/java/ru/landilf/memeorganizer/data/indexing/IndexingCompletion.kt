package ru.landilf.memeorganizer.data.indexing

import androidx.room.withTransaction
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.data.storage.database.AppDatabase
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingStatus

private const val MAX_FAILURE_MESSAGE_LENGTH = 200
private const val MAX_ATTEMPTS = 3

internal class IndexingCompletion
private constructor(
    val status: MediaIndexingStatus,
    val attempts: Int,
    val reason: String?,
    val releaseTag: () -> String?,
) {
    suspend fun record(
        database: AppDatabase,
        memeId: Long,
        runId: Long,
        startedAtMillis: Long,
        finishedAtMillis: Long,
    ): Boolean =
        withContext(NonCancellable) {
            database.withTransaction {
                val updated =
                    database
                        .mediaIndexingDao()
                        .finishIfRunning(
                            memeId,
                            runId,
                            MediaIndexingStatus.Running.storageValue,
                            status.storageValue,
                            attempts,
                            reason,
                            finishedAtMillis,
                            releaseTag(),
                        ) > 0
                if (updated && status != MediaIndexingStatus.Pending) {
                    database
                        .mediaIndexingRunDao()
                        .recordTerminalResult(
                            runId = runId,
                            completedIncrement =
                                if (status == MediaIndexingStatus.Partial) 1 else 0,
                            failedIncrement = if (status == MediaIndexingStatus.Failed) 1 else 0,
                            durationMillis = finishedAtMillis - startedAtMillis,
                            finishedAtMillis = finishedAtMillis,
                        )
                }
                updated
            }
        }

    companion object {
        fun success(attempts: Int, release: String, activeRelease: () -> String?) =
            IndexingCompletion(MediaIndexingStatus.Partial, attempts, null) {
                release.takeIf { activeRelease() == it }
            }

        fun failure(previousFailures: Int, error: Exception): IndexingCompletion {
            // WorkManager also counts process restarts. Only processing failures exhaust retries.
            val attempts = previousFailures + 1
            val status =
                if (attempts >= MAX_ATTEMPTS) MediaIndexingStatus.Failed
                else MediaIndexingStatus.Pending
            return IndexingCompletion(status, attempts, error.toFailureReason()) { null }
        }
    }
}

private fun Throwable.toFailureReason(): String = buildString {
    append(this@toFailureReason.javaClass.simpleName)
    message?.take(MAX_FAILURE_MESSAGE_LENGTH)?.takeIf(String::isNotBlank)?.let { detail ->
        append(": ")
        append(detail)
    }
}

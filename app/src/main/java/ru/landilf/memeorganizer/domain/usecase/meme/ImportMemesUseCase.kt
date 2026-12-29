package ru.landilf.memeorganizer.domain.usecase.meme

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import ru.landilf.memeorganizer.domain.model.importing.ImportProgress
import ru.landilf.memeorganizer.domain.model.importing.ImportResult
import ru.landilf.memeorganizer.domain.model.importing.ImportSource
import ru.landilf.memeorganizer.domain.repository.ChangeBackupScheduler
import ru.landilf.memeorganizer.domain.repository.MemeRepository

@Singleton
class ImportMemesUseCase
@Inject
constructor(
    private val memeRepository: MemeRepository,
    private val backups: ChangeBackupScheduler,
) {
    private val batches = MutableStateFlow(0)

    suspend fun awaitIdle() {
        batches.first { it == 0 }
    }

    /** Each collection starts a new import; cancellation stops the current batch. */
    operator fun invoke(sources: List<ImportSource>): Flow<ImportProgress> {
        val pendingSources = sources.toList()
        return flow {
                emit(ImportProgress(total = pendingSources.size, completed = 0))
                var requestedBackup = false
                pendingSources.forEachIndexed { index, source ->
                    val result = memeRepository.importMeme(source)
                    // Register before reporting success. The worker waits for all batches to
                    // finish.
                    if (!requestedBackup && result is ImportResult.Imported) {
                        backups.afterChanges()
                        requestedBackup = true
                    }
                    emit(
                        ImportProgress(
                            total = pendingSources.size,
                            completed = index + 1,
                            latestSource = source,
                            latestResult = result,
                        )
                    )
                }
            }
            .onStart { batches.update { it + 1 } }
            .onCompletion { batches.update { it - 1 } }
    }
}

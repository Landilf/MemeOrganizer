package ru.landilf.memeorganizer

import android.app.Application
import androidx.core.net.toUri
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import javax.inject.Provider
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.data.backup.AutomaticBackupScheduler
import ru.landilf.memeorganizer.data.indexing.MediaIndexingRepositoryImpl
import ru.landilf.memeorganizer.data.storage.dao.MemeDao
import ru.landilf.memeorganizer.data.storage.database.AppDatabase
import ru.landilf.memeorganizer.domain.model.settings.BackupMode
import ru.landilf.memeorganizer.domain.repository.AppSettingsRepository
import ru.landilf.memeorganizer.domain.repository.LibraryBackupRepository
import ru.landilf.memeorganizer.domain.usecase.meme.ImportMemesUseCase

@HiltAndroidApp
class MemeOrganizerApplication : Application() {
    @Inject lateinit var settingsRepository: AppSettingsRepository
    @Inject lateinit var automaticBackupScheduler: AutomaticBackupScheduler

    @Inject lateinit var indexing: Provider<MediaIndexingRepositoryImpl>
    @Inject lateinit var database: Provider<AppDatabase>
    @Inject lateinit var backups: Provider<LibraryBackupRepository>
    @Inject lateinit var imports: Provider<ImportMemesUseCase>
    @Inject lateinit var memes: Provider<MemeDao>

    override fun onCreate() {
        super.onCreate()
        AppLogger.initialize(this)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        scope.launch(Dispatchers.IO) {
            try {
                indexing.get().recoverOnStartup()
            } catch (error: Exception) {
                AppLogger.mlError(error) { "media_indexing.reconcile.failed" }
            }
        }
        scope.launch {
            ru.landilf.memeorganizer.data.storage.TrashCleanupWorker.schedule(
                this@MemeOrganizerApplication
            )
            settingsRepository
                .observeSettings()
                .map {
                    Triple(it.backupMode, it.automaticBackupDirectoryUri, it.automaticBackupPeriod)
                }
                .distinctUntilChanged()
                .collectLatest { (mode, directory, period) ->
                    if (mode != BackupMode.Scheduled) automaticBackupScheduler.cancelPeriodic()
                    if (mode != BackupMode.Changes) automaticBackupScheduler.cancelChanges()
                    if (directory == null) return@collectLatest
                    when (mode) {
                        BackupMode.Manual -> Unit
                        BackupMode.Scheduled -> {
                            memes.get().observeHasActiveMedia().first { it }
                            automaticBackupScheduler.schedule(period)
                        }
                        BackupMode.Changes -> watchChanges(directory)
                    }
                }
        }
    }

    private suspend fun watchChanges(directory: String) {
        automaticBackupScheduler.scheduleIntegrityCheck()
        database
            .get()
            .invalidationTracker
            .createFlow("memes", "tags", "meme_tags", "albums", "album_memes")
            .collectLatest {
                delay(1_500.milliseconds)
                imports.get().awaitIdle()
                val changed =
                    try {
                        backups.get().needsBackup(directory.toUri())
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLogger.app { "backup.observe.failed type=${e.javaClass.simpleName}" }
                        true
                    }
                if (changed) automaticBackupScheduler.afterChanges()
            }
    }
}

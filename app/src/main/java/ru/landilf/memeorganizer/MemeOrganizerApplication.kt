package ru.landilf.memeorganizer

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import javax.inject.Provider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.data.backup.AutomaticBackupScheduler
import ru.landilf.memeorganizer.data.indexing.MediaIndexingRepositoryImpl
import ru.landilf.memeorganizer.domain.repository.AppSettingsRepository

@HiltAndroidApp
class MemeOrganizerApplication : Application() {
    @Inject lateinit var settingsRepository: AppSettingsRepository
    @Inject lateinit var automaticBackupScheduler: AutomaticBackupScheduler

    @Inject lateinit var indexing: Provider<MediaIndexingRepositoryImpl>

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
            val settings = settingsRepository.observeSettings().first()
            if (settings.automaticBackupEnabled && settings.automaticBackupDirectoryUri != null) {
                automaticBackupScheduler.schedule(settings.automaticBackupPeriod)
            }
        }
    }
}

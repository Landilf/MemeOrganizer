package ru.landilf.memeorganizer.data.storage

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.data.storage.dao.MemeDao
import ru.landilf.memeorganizer.data.storage.repository.MemeDetailsRepositoryImpl
import ru.landilf.memeorganizer.domain.repository.AppSettingsRepository

class TrashCleanupWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun settings(): AppSettingsRepository

        fun memes(): MemeDao

        fun details(): MemeDetailsRepositoryImpl
    }

    override suspend fun doWork(): Result {
        val deps = EntryPointAccessors.fromApplication(applicationContext, Dependencies::class.java)
        return try {
            val settings = deps.settings().observeSettings().first()
            val days = settings.trashDays
            if (settings.useTrash && days in listOf(7, 14, 30)) {
                val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days.toLong())
                val ids = deps.memes().expired(cutoff)
                deps.details().purge(ids.toSet(), cutoff)
            }
            Result.success()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            AppLogger.app { "trash.cleanup.failed type=${error.javaClass.simpleName}" }
            Result.failure()
        }
    }

    companion object {
        fun schedule(context: Context) {
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(
                    "trash_cleanup",
                    ExistingPeriodicWorkPolicy.KEEP,
                    PeriodicWorkRequestBuilder<TrashCleanupWorker>(1, TimeUnit.DAYS).build(),
                )
        }
    }
}

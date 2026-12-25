package ru.landilf.memeorganizer.data.update

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.MainActivity
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.core.logging.AppLogger

enum class UpdateKind(val id: Int) {
    App(502),
    Model(503),
}

@Singleton
class UpdateNotifier
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val history: UpdateHistoryStore,
) {
    private val lastProgress = mutableMapOf<UpdateKind, Pair<Int, Boolean>>()

    suspend fun <T> track(kind: UpdateKind, version: String, block: suspend () -> T): T {
        val started = System.currentTimeMillis()
        var result = UpdateHistoryResult.Failed
        runCatching { progress(kind, 0, 0) }
        return try {
            block().also {
                result = UpdateHistoryResult.Success
                runCatching { finished(kind, true) }
            }
        } catch (error: CancellationException) {
            result = UpdateHistoryResult.Cancelled
            runCatching { clear(kind) }
            throw error
        } catch (error: Exception) {
            runCatching { finished(kind, false) }
            throw error
        } finally {
            withContext(NonCancellable) {
                try {
                    history.record(kind, version, started, result)
                } catch (error: Exception) {
                    AppLogger.app {
                        "update.history.write_failed type=${error.javaClass.simpleName}"
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    fun progress(kind: UpdateKind, downloaded: Long, total: Long, installing: Boolean = false) {
        if (!canNotify()) return
        val percent =
            if (total > 0) ((downloaded.toDouble() / total) * 100).toInt().coerceIn(0, 100) else 0
        val state = percent to (installing || total <= 0)
        if (lastProgress[kind] == state) return
        lastProgress[kind] = state
        channel()
        val title =
            context.getString(
                if (kind == UpdateKind.App) R.string.update_notification_app_title
                else R.string.update_notification_model_title
            )
        val message =
            context.getString(
                if (installing) R.string.model_update_installing
                else R.string.update_notification_downloading
            )
        NotificationManagerCompat.from(context)
            .notify(
                kind.id,
                builder(title, message)
                    .setOnlyAlertOnce(true)
                    .setOngoing(true)
                    .setProgress(100, percent, installing || total <= 0)
                    .build(),
            )
    }

    @SuppressLint("MissingPermission")
    fun finished(kind: UpdateKind, success: Boolean) {
        synchronized(this) { lastProgress.remove(kind) }
        if (!canNotify()) return
        channel()
        val title =
            context.getString(
                if (kind == UpdateKind.App) R.string.update_notification_app_title
                else R.string.update_notification_model_title
            )
        val message =
            context.getString(
                if (!success) R.string.update_notification_failed
                else if (kind == UpdateKind.App) R.string.update_notification_app_ready
                else R.string.update_notification_model_ready
            )
        NotificationManagerCompat.from(context)
            .notify(kind.id, builder(title, message).setAutoCancel(true).build())
    }

    fun clear(kind: UpdateKind) {
        synchronized(this) { lastProgress.remove(kind) }
        NotificationManagerCompat.from(context).cancel(kind.id)
    }

    private fun canNotify() =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED

    private fun channel() {
        context
            .getSystemService(NotificationManager::class.java)
            .createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.update_notification_channel),
                    NotificationManager.IMPORTANCE_LOW,
                )
            )
    }

    private fun builder(title: String, message: String): NotificationCompat.Builder {
        val intent =
            PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(message)
            .setContentIntent(intent)
    }

    private companion object {
        const val CHANNEL_ID = "update_downloads"
    }
}

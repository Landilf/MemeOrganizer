package ru.landilf.memeorganizer.presentation.library

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.domain.repository.SharePreferences

internal data class ShareTarget(
    val component: ComponentName,
    val mime: String,
    val label: String,
    val info: ResolveInfo,
)

internal data class ShareApps(
    val main: List<ShareTarget>,
    val extra: List<ShareTarget>,
    val preferences: SharePreferences,
    val catalog: ShareCatalog,
)

// Keep both sets of handlers while the sheet is open. Changing a preference only reroutes them.
internal class ShareCatalog(val standard: List<ShareTarget>, val files: List<ShareTarget>) {
    val mediaPackages = standard.map { it.component.packageName }.toSet()
    val filePackages = files.map { it.component.packageName }.toSet()

    fun arrange(meme: Meme, preferences: SharePreferences): ShareApps {
        val actions =
            shareRoutes(meme.mimeType, standard, files, meme.mediaType, preferences.fileTypes) {
                    it.component.packageName
                }
                .map { it.first }
                .distinctBy { it.component }
                .sortedWith(
                    shareOrder(preferences.counts, { it.component.packageName }, { it.label })
                )
        val (visible, more) =
            actions.partition {
                isShareActionVisible(
                    it.component.packageName,
                    it.component.className,
                    preferences.visibility,
                )
            }
        return ShareApps(visible, more, preferences, this)
    }
}

internal fun Context.shareTargets(meme: Meme, preferences: SharePreferences): ShareApps {
    val pm = packageManager
    fun matches(type: String) =
        pm.queryIntentActivities(
                Intent(Intent.ACTION_SEND).setType(type),
                PackageManager.MATCH_DEFAULT_ONLY,
            )
            .filter {
                val activity = it.activityInfo
                activity.exported &&
                    activity.packageName != packageName &&
                    (activity.permission == null ||
                        checkSelfPermission(activity.permission) ==
                            PackageManager.PERMISSION_GRANTED)
            }
            .map { info ->
                val activity = info.activityInfo
                ShareTarget(
                    ComponentName(activity.packageName, activity.name),
                    type,
                    info.loadLabel(pm).toString(),
                    info,
                )
            }
    return ShareCatalog(matches(meme.mimeType), matches(FILE_MIME)).arrange(meme, preferences)
}

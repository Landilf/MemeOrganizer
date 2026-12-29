package ru.landilf.memeorganizer.presentation.media

import android.Manifest.permission.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

private fun permissions() =
    when {
        Build.VERSION.SDK_INT >= 34 ->
            arrayOf(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO, READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 -> arrayOf(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO)
        else -> arrayOf(READ_EXTERNAL_STORAGE)
    }

private fun Context.mediaGrants() =
    permissions().filterTo(mutableSetOf()) {
        checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }

internal data class BrowserPermissions(
    val access: Boolean,
    val partial: Boolean,
    val revision: Int,
    val openSettings: () -> Unit,
    val request: () -> Unit,
)

@Composable
internal fun rememberBrowserPermissions(
    mode: BrowserMode,
    vm: MediaBrowserViewModel,
    resetPreview: () -> Unit,
): BrowserPermissions {
    val trash = mode == BrowserMode.Trash
    val context = LocalContext.current
    var albumRevision by remember { mutableIntStateOf(0) }
    var grants by
        remember(mode) { mutableStateOf(if (trash) emptySet<String>() else context.mediaGrants()) }
    val access = trash || grants.isNotEmpty()
    var requested by rememberSaveable { mutableStateOf(false) }
    val partial =
        !trash &&
            Build.VERSION.SDK_INT >= 34 &&
            READ_MEDIA_VISUAL_USER_SELECTED in grants &&
            (READ_MEDIA_IMAGES !in grants || READ_MEDIA_VIDEO !in grants)
    fun refreshAccess(force: Boolean = false) {
        val current = context.mediaGrants()
        if (!force && current == grants) return
        albumRevision++
        grants = current
        resetPreview()
        vm.clearSelection()
        if (current.isNotEmpty()) vm.load(mode)
    }

    if (!trash) {
        var stopped by remember { mutableStateOf(false) }
        LifecycleEventEffect(Lifecycle.Event.ON_STOP) { stopped = true }
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
            // Android can change the allowed photos without changing permission flags.
            refreshAccess(force = stopped && partial)
            stopped = false
        }
    }
    val request =
        rememberLauncherForActivityResult(RequestMultiplePermissions()) {
            refreshAccess(force = true)
        }
    val settings = rememberLauncherForActivityResult(StartActivityForResult()) { refreshAccess() }
    fun openPermissions() {
        val intent =
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null),
            )
        try {
            settings.launch(intent)
        } catch (_: android.content.ActivityNotFoundException) {
            request.launch(permissions())
        }
    }
    LaunchedEffect(mode) {
        if (access && (vm.loading || vm.error)) vm.load(mode)
        else if (!access && !requested) {
            requested = true
            request.launch(permissions())
        }
    }

    return BrowserPermissions(access, partial, albumRevision, ::openPermissions) {
        request.launch(permissions())
    }
}

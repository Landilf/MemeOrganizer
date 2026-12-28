package ru.landilf.memeorganizer.presentation.settings

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import java.io.File
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.presentation.common.AppLinearProgressIndicator as LinearProgressIndicator
import ru.landilf.memeorganizer.presentation.common.ButtonLabel
import ru.landilf.memeorganizer.presentation.common.ConfirmationDialog
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

@Composable
fun AppUpdateDialog(state: AppUpdateUiState, viewModel: AppUpdateViewModel) {
    val context = LocalContext.current
    var permissionDialog by remember { mutableStateOf(false) }

    fun startInstaller(apk: File) {
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
            context.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
            viewModel.clearDownloadedApk()
        } catch (_: Exception) {
            viewModel.clearDownloadedApk(AppUpdateNotice.Error)
        }
    }

    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            val apk = state.downloadedApk ?: return@rememberLauncherForActivityResult
            if (context.packageManager.canRequestPackageInstalls()) {
                startInstaller(apk)
            } else {
                viewModel.clearDownloadedApk(AppUpdateNotice.PermissionDenied)
            }
        }

    LaunchedEffect(state.downloadedApk) {
        val apk = state.downloadedApk ?: return@LaunchedEffect
        if (context.packageManager.canRequestPackageInstalls()) startInstaller(apk)
        else permissionDialog = true
    }

    if (state.failureVisible) {
        val message =
            when (state.notice) {
                AppUpdateNotice.Offline -> R.string.settings_model_update_offline
                AppUpdateNotice.Incompatible -> R.string.settings_app_update_incompatible
                AppUpdateNotice.PermissionDenied -> R.string.settings_app_update_permission_denied
                else -> R.string.settings_app_update_error
            }
        AlertDialog(
            onDismissRequest = viewModel::dismissFailure,
            title = { Text(stringResource(R.string.app_update_progress_title)) },
            text = { Text(stringResource(message)) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissFailure) {
                    ButtonLabel(stringResource(R.string.ok_button))
                }
            },
        )
        return
    }

    if (permissionDialog) {
        ConfirmationDialog(
            title = R.string.app_update_permission_title,
            message = R.string.app_update_permission_message,
            confirmLabel = R.string.dialog_open_settings,
            onConfirm = {
                permissionDialog = false
                try {
                    permissionLauncher.launch(
                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                            .setData("package:${context.packageName}".toUri())
                    )
                } catch (_: Exception) {
                    viewModel.clearDownloadedApk(AppUpdateNotice.Error)
                }
            },
            onDismiss = {
                permissionDialog = false
                viewModel.clearDownloadedApk(AppUpdateNotice.PermissionDenied)
            },
        )
    }

    state.downloadProgress?.let { progress ->
        var cancelling by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.app_update_progress_title)) },
            text = {
                Column {
                    Text(
                        stringResource(
                            if (cancelling) R.string.operation_cancelling
                            else R.string.app_update_downloading
                        )
                    )
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.section),
                    )
                    Text(
                        stringResource(
                            R.string.model_update_progress_percent,
                            (progress * 100).toInt(),
                        )
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        cancelling = true
                        viewModel.cancelDownload()
                    },
                    enabled = !cancelling,
                ) {
                    ButtonLabel(stringResource(R.string.cancel_button))
                }
            },
        )
        return
    }
    val release = state.available ?: return
    ConfirmationDialog(
        title = { Text(stringResource(R.string.app_update_available_title)) },
        message = {
            Text(
                stringResource(
                    R.string.app_update_available_message,
                    release.tag,
                    release.size / (1024f * 1024f),
                )
            )
        },
        confirmLabel = R.string.dialog_download,
        onConfirm = { viewModel.download(release) },
        onDismiss = { viewModel.postpone(release) },
    )
}

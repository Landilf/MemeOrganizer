package ru.landilf.memeorganizer.presentation.importing

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.data.media.OriginalRemoval
import ru.landilf.memeorganizer.domain.model.importing.Original
import ru.landilf.memeorganizer.domain.repository.AppSettingsRepository
import ru.landilf.memeorganizer.domain.repository.LibraryBackupRepository
import ru.landilf.memeorganizer.presentation.common.AppLinearProgressIndicator

@HiltViewModel
internal class RemovalViewModel
@Inject
constructor(
    private val removal: OriginalRemoval,
    private val backups: LibraryBackupRepository,
    private val settings: AppSettingsRepository,
    private val imports: ru.landilf.memeorganizer.domain.usecase.meme.ImportMemesUseCase,
) : ViewModel() {
    val backupSettings = settings.observeSettings()
    var backupFirst = true
    var backupFailed by mutableStateOf(false)
    var saving by mutableStateOf(false)

    private var operation: Job? = null
    var active: List<Original>? = null
        private set

    val requests = Channel<PendingIntent>(Channel.RENDEZVOUS)
    @Volatile private var response = CompletableDeferred<Boolean>()
    var result by mutableStateOf<Set<Uri>?>(null)
        private set

    var started by mutableStateOf(false)
        private set

    fun answer(approved: Boolean) {
        response.complete(approved)
    }

    fun denied() {
        started = true
        result = emptySet()
    }

    fun start(originals: List<Original>) {
        if (started) return
        started = true
        active = originals
        operation = viewModelScope.launch {
            if (backupFirst) {
                saving = true
                try {
                    imports.awaitIdle()
                    val current = settings.observeSettings().first()
                    val directory = requireNotNull(current.automaticBackupDirectoryUri)
                    checkNotNull(
                        backups.saveArchive(
                            directory.toUri(),
                            false,
                            current.backupCopies,
                            originals.mapTo(hashSetOf()) { it.hash },
                        )
                    )
                    settings.recordAutomaticBackupSuccess(directory, System.currentTimeMillis())
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    backupFailed = true
                    result = emptySet()
                    return@launch
                } finally {
                    saving = false
                }
            }
            result =
                removal.remove(originals) {
                    response = CompletableDeferred()
                    requests.send(it)
                    response.await()
                }
        }
    }

    fun reset() {
        operation?.cancel()
        backupFirst = true
        backupFailed = false
        active = null
        started = false
        result = null
    }
}

@Composable
internal fun OriginalRemovalDialog(
    items: List<Original>,
    summary: String = "",
    vm: RemovalViewModel = hiltViewModel(),
    onDone: (Set<Uri>) -> Unit,
) {
    val context = LocalContext.current
    if (vm.active != null && vm.active !== items) {
        LaunchedEffect(items) { vm.reset() }
        return
    }
    val needsOriginalAccess =
        Build.VERSION.SDK_INT >= 29 &&
            items.any { it.source.startsWith("content://media/") } &&
            context.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) !=
                PackageManager.PERMISSION_GRANTED
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            if (it) vm.start(items) else vm.denied()
        }
    val delete =
        rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
            vm.answer(it.resultCode == Activity.RESULT_OK)
        }
    LaunchedEffect(vm) {
        for (request in vm.requests) {
            try {
                delete.launch(IntentSenderRequest.Builder(request).build())
            } catch (_: Exception) {
                vm.answer(false)
            }
        }
    }
    val result = vm.result
    if (!vm.started) {
        val backupSettings by vm.backupSettings.collectAsStateWithLifecycle(initialValue = null)
        val configured = backupSettings?.automaticBackupDirectoryUri != null
        fun proceed(backup: Boolean) {
            vm.backupFirst = backup
            when {
                Build.VERSION.SDK_INT <= 28 ->
                    permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                needsOriginalAccess -> permission.launch(Manifest.permission.ACCESS_MEDIA_LOCATION)
                else -> vm.start(items)
            }
        }
        AlertDialog(
            title = { Text(stringResource(R.string.originals_confirm_title, items.size)) },
            text = {
                val note =
                    if (needsOriginalAccess) stringResource(R.string.originals_metadata) else ""
                val backupNote =
                    when {
                        backupSettings == null -> ""
                        !configured ->
                            stringResource(R.string.settings_automatic_backup_directory_required)
                        backupSettings?.automaticBackupLastError != null ->
                            stringResource(R.string.backup_failed_notice)
                        else ->
                            stringResource(
                                R.string.backup_originals_location,
                                backupSettings?.automaticBackupDirectoryName
                                    ?: stringResource(R.string.settings_tab_backup),
                            )
                    }
                Text(
                    summary +
                        stringResource(R.string.originals_confirm) +
                        note +
                        "\n\n" +
                        backupNote,
                    Modifier.verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                TextButton(enabled = configured, onClick = { proceed(true) }) {
                    Text(stringResource(R.string.backup_first))
                }
            },
            dismissButton = {
                TextButton(onClick = { onDone(emptySet()) }) {
                    Text(stringResource(R.string.cancel_button))
                }
                TextButton(onClick = { proceed(false) }) {
                    Text(
                        stringResource(R.string.delete_without_backup),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            onDismissRequest = { onDone(emptySet()) },
        )
    } else {
        fun finish() {
            if (result != null) {
                vm.reset()
                onDone(result)
            }
        }
        AlertDialog(
            onDismissRequest = ::finish,
            title = { Text(stringResource(R.string.originals_title)) },
            text = {
                if (vm.backupFailed) Text(stringResource(R.string.backup_first_error))
                else if (vm.saving) Text(stringResource(R.string.settings_library_backup_creating))
                else if (result == null) AppLinearProgressIndicator()
                else
                    Text(
                        stringResource(
                            R.string.originals_result,
                            result.size,
                            items.size - result.size,
                        )
                    )
            },
            confirmButton = {
                if (result != null)
                    TextButton(onClick = ::finish) { Text(stringResource(R.string.ok_button)) }
            },
        )
    }
}

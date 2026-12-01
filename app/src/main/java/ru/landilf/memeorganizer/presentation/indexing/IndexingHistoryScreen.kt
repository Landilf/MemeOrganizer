package ru.landilf.memeorganizer.presentation.indexing

import ru.landilf.memeorganizer.presentation.common.AppCircularProgressIndicator as CircularProgressIndicator
import ru.landilf.memeorganizer.presentation.common.AppLinearProgressIndicator as LinearProgressIndicator
import ru.landilf.memeorganizer.presentation.theme.AppSpacing
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.data.indexing.ActiveIndexingStage
import ru.landilf.memeorganizer.data.indexing.IndexingStage
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingProgress
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingRun
import ru.landilf.memeorganizer.presentation.common.ConfirmationDialog
import ru.landilf.memeorganizer.presentation.common.EmptyState
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IndexingHistoryScreen(
    progress: MediaIndexingProgress?,
    runs: List<MediaIndexingRun>,
    loading: Boolean,
    activeStages: List<ActiveIndexingStage>,
    queuePaused: Boolean,
    waitingForModel: Boolean,
    onOpenModelSettings: () -> Unit,
    onPauseQueue: () -> Unit,
    onResumeQueue: () -> Unit,
    onCancelQueue: () -> Unit,
    clearError: Boolean,
    onClearHistory: () -> Unit,
    onDismissClearError: () -> Unit,
    onBack: () -> Unit
) {
    var cancelConfirmationVisible by rememberSaveable { mutableStateOf(false) }
    var resumeAfterDismiss by rememberSaveable { mutableStateOf(false) }
    var clearConfirmationVisible by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val clearErrorMessage = stringResource(R.string.indexing_history_clear_error)
    LaunchedEffect(clearError) {
        if (clearError) {
            snackbar.showSnackbar(clearErrorMessage)
            onDismissClearError()
        }
    }
    if (clearConfirmationVisible) {
        ConfirmationDialog(
            title = R.string.indexing_history_clear_title,
            message = R.string.indexing_history_clear_message,
            onConfirm = {
                clearConfirmationVisible = false
                onClearHistory()
            },
            onDismiss = { clearConfirmationVisible = false }
        )
    }
    if (cancelConfirmationVisible) {
        ConfirmationDialog(
            title = R.string.indexing_cancel_title,
            message = R.string.indexing_cancel_message,
            onConfirm = {
                cancelConfirmationVisible = false
                resumeAfterDismiss = false
                onCancelQueue()
            },
            onDismiss = {
                cancelConfirmationVisible = false
                if (resumeAfterDismiss) onResumeQueue()
                resumeAfterDismiss = false
            }
        )
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.indexing_history_title)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    navigationIconContentColor = MaterialTheme.colorScheme.primary,
                    actionIconContentColor = MaterialTheme.colorScheme.primary
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back_button)
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { clearConfirmationVisible = true },
                        enabled = runs.any { !it.isActive }
                    ) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = stringResource(R.string.indexing_history_clear)
                        )
                    }
                }
            )
        }
    ) { padding ->
        if (loading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (runs.isEmpty()) {
            EmptyState(
                message = stringResource(R.string.indexing_history_empty),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(padding)
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.element)
            ) {
                progress?.let { current ->
                    item {
                        IndexingProgressCard(
                            progress = current,
                            activeStages = activeStages,
                            queuePaused = queuePaused,
                            waitingForModel = waitingForModel,
                            onOpenModelSettings = onOpenModelSettings,
                            onPauseQueue = onPauseQueue,
                            onResumeQueue = onResumeQueue,
                            onCancelQueue = {
                                resumeAfterDismiss = !queuePaused
                                if (resumeAfterDismiss) onPauseQueue()
                                cancelConfirmationVisible = true
                            },
                            modifier = Modifier.fillMaxWidth().padding(
                                horizontal = AppSpacing.subsection,
                                vertical = AppSpacing.element
                            )
                        )
                    }
                }
                items(runs.filterNot { it.isActive }, key = MediaIndexingRun::id) { run ->
                    IndexingRunCard(
                        run = run,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.subsection)
                    )
                }
            }
        }
    }
}

@Composable
fun IndexingProgressCard(
    progress: MediaIndexingProgress,
    activeStages: List<ActiveIndexingStage>,
    queuePaused: Boolean,
    waitingForModel: Boolean,
    onOpenModelSettings: () -> Unit,
    onPauseQueue: () -> Unit,
    onResumeQueue: () -> Unit,
    onCancelQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    val now by produceState(System.currentTimeMillis(), progress) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1_000)
        }
    }
    Card(modifier) {
        Column(
            modifier = Modifier.padding(AppSpacing.section),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.element)
        ) {
            Text(
                stringResource(
                    R.string.indexing_progress_title,
                    progress.processedCount,
                    progress.totalCount
                ),
                style = MaterialTheme.typography.titleMedium
            )
            LinearProgressIndicator(
                progress = { progress.fraction },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.inversePrimary
            )
            activeStages.sortedBy { it.memeId }.forEach { active ->
                Text(active.fileName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(when (active.stage) {
                        IndexingStage.Ocr -> R.string.indexing_stage_ocr
                        IndexingStage.PreparingAudio -> R.string.indexing_stage_preparing_audio
                        IndexingStage.ExtractingAudio -> R.string.indexing_stage_extracting_audio
                        IndexingStage.RecognizingSpeech -> R.string.indexing_stage_recognizing_speech
                        IndexingStage.IndexingText -> R.string.indexing_stage_indexing_text
                    }),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Text(
                stringResource(
                    R.string.indexing_progress_elapsed,
                    formatDuration(progress.elapsedMillis(now))
                ),
                style = MaterialTheme.typography.bodyMedium
            )
            if (queuePaused || !waitingForModel) Text(
                text = if (queuePaused) {
                    stringResource(R.string.indexing_progress_paused)
                } else {
                    progress.estimatedRemainingMillis(now, activeStages.map { it.startedAtMillis })?.let { remaining ->
                        stringResource(R.string.indexing_progress_remaining, formatDuration(remaining))
                    } ?: stringResource(R.string.indexing_progress_estimating)
                },
                style = MaterialTheme.typography.bodyMedium
            )
            if (waitingForModel) {
                Text(
                    text = stringResource(R.string.indexing_waiting_for_model),
                    modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Button(onClick = onOpenModelSettings, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.indexing_open_model_settings))
                }
            }
            if (progress.failedCount > 0) {
                Text(
                    stringResource(R.string.indexing_progress_failed, progress.failedCount),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            OutlinedButton(
                onClick = if (queuePaused) onResumeQueue else onPauseQueue,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    stringResource(
                        if (queuePaused) R.string.indexing_resume else R.string.indexing_pause
                    )
                )
            }
            OutlinedButton(
                onClick = onCancelQueue,
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                ),
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.indexing_cancel)) }
        }
    }
}

@Composable
private fun IndexingRunCard(run: MediaIndexingRun, modifier: Modifier = Modifier) {
    val now by produceState(System.currentTimeMillis(), run) {
        while (run.isActive) {
            value = System.currentTimeMillis()
            delay(1_000)
        }
    }
    val endedAtMillis = run.finishedAtMillis ?: now
    Card(modifier) {
        Column(
            modifier = Modifier.padding(AppSpacing.section),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.caption)
        ) {
            Text(
                text = when {
                    run.isActive -> {
                        stringResource(R.string.indexing_history_running)
                    }

                    run.isCancelled -> stringResource(R.string.indexing_history_cancelled)
                    else -> {
                        stringResource(R.string.indexing_history_completed)
                    }
                },
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                stringResource(
                    R.string.indexing_history_started,
                    DateFormat.getDateTimeInstance().format(Date(run.startedAtMillis))
                ),
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                stringResource(
                    R.string.indexing_history_result,
                    run.processedCount,
                    run.totalCount,
                    run.failedCount
                ),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                stringResource(
                    R.string.indexing_history_duration,
                    formatDuration(run.elapsedMillis(endedAtMillis))
                ),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun formatDuration(milliseconds: Long): String {
    val seconds = (milliseconds.coerceAtLeast(0) / 1_000).toInt()
    return when {
        seconds < 60 -> stringResource(R.string.indexing_duration_seconds, seconds)
        seconds < 3_600 -> stringResource(
            R.string.indexing_duration_minutes_seconds,
            seconds / 60,
            seconds % 60
        )

        else -> stringResource(
            R.string.indexing_duration_hours_minutes,
            seconds / 3_600,
            (seconds % 3_600) / 60
        )
    }
}

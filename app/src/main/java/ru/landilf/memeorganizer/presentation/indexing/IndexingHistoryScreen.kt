package ru.landilf.memeorganizer.presentation.indexing

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.data.indexing.ActiveIndexingStage
import ru.landilf.memeorganizer.data.indexing.IndexingEstimateData
import ru.landilf.memeorganizer.data.indexing.IndexingStage
import ru.landilf.memeorganizer.data.update.UpdateHistoryEntry
import ru.landilf.memeorganizer.data.update.UpdateHistoryResult
import ru.landilf.memeorganizer.data.update.UpdateKind
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingProgress
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingRun
import ru.landilf.memeorganizer.domain.model.ml.estimateIndexingRemaining
import ru.landilf.memeorganizer.presentation.common.AnimatedExpander
import ru.landilf.memeorganizer.presentation.common.AppCircularProgressIndicator as CircularProgressIndicator
import ru.landilf.memeorganizer.presentation.common.AppLinearProgressIndicator as LinearProgressIndicator
import ru.landilf.memeorganizer.presentation.common.ConfirmationDialog
import ru.landilf.memeorganizer.presentation.common.EmptyState
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IndexingHistoryScreen(
    progress: MediaIndexingProgress?,
    runs: List<MediaIndexingRun>,
    updateRuns: List<UpdateHistoryEntry>,
    loading: Boolean,
    activeStages: List<ActiveIndexingStage>,
    estimateData: IndexingEstimateData?,
    queuePaused: Boolean,
    waitingForModel: Boolean,
    onOpenModelSettings: () -> Unit,
    onPauseQueue: () -> Unit,
    onResumeQueue: () -> Unit,
    onCancelQueue: () -> Unit,
    clearError: Boolean,
    onClearHistory: () -> Unit,
    onDismissClearError: () -> Unit,
    onBack: () -> Unit,
) {
    var cancelConfirmationVisible by rememberSaveable { mutableStateOf(false) }
    var resumeAfterDismiss by rememberSaveable { mutableStateOf(false) }
    var clearConfirmationVisible by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf(HistoryFilter.All) }
    val visibleEntries =
        remember(runs, updateRuns, filter) { filterHistory(runs, updateRuns, filter) }
    val showProgress =
        (filter == HistoryFilter.All || filter == HistoryFilter.Indexing) && progress != null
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
            confirmLabel = R.string.dialog_clear,
            onConfirm = {
                clearConfirmationVisible = false
                onClearHistory()
            },
            onDismiss = { clearConfirmationVisible = false },
        )
    }
    if (cancelConfirmationVisible) {
        ConfirmationDialog(
            title = R.string.indexing_cancel_title,
            message = R.string.indexing_cancel_message,
            confirmLabel = R.string.dialog_cancel_processing,
            dismissLabel = R.string.dialog_continue,
            onConfirm = {
                cancelConfirmationVisible = false
                resumeAfterDismiss = false
                onCancelQueue()
            },
            onDismiss = {
                cancelConfirmationVisible = false
                if (resumeAfterDismiss) onResumeQueue()
                resumeAfterDismiss = false
            },
        )
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.indexing_history_title)) },
                colors =
                    TopAppBarDefaults.topAppBarColors(
                        navigationIconContentColor = MaterialTheme.colorScheme.primary,
                        actionIconContentColor = MaterialTheme.colorScheme.primary,
                    ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back_button),
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { clearConfirmationVisible = true },
                        enabled = runs.any { !it.isActive } || updateRuns.isNotEmpty(),
                    ) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = stringResource(R.string.indexing_history_clear),
                        )
                    }
                },
            )
        },
    ) { padding ->
        if (loading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            Column(Modifier.fillMaxSize().padding(padding)) {
                Row(
                    Modifier.fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = AppSpacing.subsection),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.element),
                ) {
                    HistoryFilter.entries.forEach { option ->
                        FilterChip(
                            selected = filter == option,
                            onClick = { filter = option },
                            label = { Text(stringResource(option.label)) },
                        )
                    }
                }
                if (!showProgress && visibleEntries.isEmpty()) {
                    EmptyState(
                        message = stringResource(R.string.indexing_history_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                } else
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.element),
                    ) {
                        if (showProgress)
                            progress?.let { current ->
                                item {
                                    IndexingProgressCard(
                                        progress = current,
                                        activeStages = activeStages,
                                        estimateData = estimateData,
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
                                        modifier =
                                            Modifier.fillMaxWidth()
                                                .padding(
                                                    horizontal = AppSpacing.subsection,
                                                    vertical = AppSpacing.element,
                                                ),
                                    )
                                }
                            }
                        items(visibleEntries, key = { it.key }) { entry ->
                            val modifier =
                                Modifier.fillMaxWidth().padding(horizontal = AppSpacing.subsection)
                            when (entry) {
                                is HistoryEntry.Indexing -> IndexingRunCard(entry.run, modifier)
                                is HistoryEntry.Update -> UpdateRunCard(entry.update, modifier)
                            }
                        }
                    }
            }
        }
    }
}

internal enum class HistoryFilter(val label: Int) {
    All(R.string.history_filter_all),
    Indexing(R.string.history_filter_indexing),
    Model(R.string.history_filter_model),
    App(R.string.history_filter_app),
}

internal sealed interface HistoryEntry {
    val startedAtMillis: Long
    val key: String

    data class Indexing(val run: MediaIndexingRun) : HistoryEntry {
        override val startedAtMillis
            get() = run.startedAtMillis

        override val key
            get() = "indexing:${run.id}"
    }

    data class Update(val update: UpdateHistoryEntry) : HistoryEntry {
        override val startedAtMillis
            get() = update.startedAtMillis

        override val key
            get() = "update:${update.id}"
    }
}

internal fun filterHistory(
    runs: List<MediaIndexingRun>,
    updates: List<UpdateHistoryEntry>,
    filter: HistoryFilter,
): List<HistoryEntry> =
    buildList {
            if (filter == HistoryFilter.All || filter == HistoryFilter.Indexing) {
                addAll(runs.filterNot { it.isActive }.map { HistoryEntry.Indexing(it) })
            }
            addAll(
                updates
                    .filter {
                        filter == HistoryFilter.All ||
                            (filter == HistoryFilter.Model && it.kind == UpdateKind.Model) ||
                            (filter == HistoryFilter.App && it.kind == UpdateKind.App)
                    }
                    .map { HistoryEntry.Update(it) }
            )
        }
        .sortedByDescending { it.startedAtMillis }

@Composable
private fun UpdateRunCard(update: UpdateHistoryEntry, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(
            Modifier.padding(AppSpacing.section),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.caption),
        ) {
            Text(
                stringResource(
                    if (update.kind == UpdateKind.Model) R.string.history_model_update
                    else R.string.history_app_update,
                    update.version,
                ),
                style = MaterialTheme.typography.titleMedium,
            )
            val result =
                when (update.result) {
                    UpdateHistoryResult.Success ->
                        if (update.kind == UpdateKind.Model) R.string.history_model_installed
                        else R.string.history_app_downloaded
                    UpdateHistoryResult.Failed -> R.string.history_update_failed
                    UpdateHistoryResult.Cancelled -> R.string.indexing_history_cancelled
                }
            Text(stringResource(result), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(
                    R.string.indexing_history_started,
                    DateFormat.getDateTimeInstance().format(Date(update.startedAtMillis)),
                ),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                stringResource(
                    R.string.indexing_history_duration,
                    formatDuration(update.finishedAtMillis - update.startedAtMillis),
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
fun IndexingProgressCard(
    progress: MediaIndexingProgress,
    activeStages: List<ActiveIndexingStage>,
    estimateData: IndexingEstimateData?,
    queuePaused: Boolean,
    waitingForModel: Boolean,
    onOpenModelSettings: () -> Unit,
    onPauseQueue: () -> Unit,
    onResumeQueue: () -> Unit,
    onCancelQueue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var filesExpanded by rememberSaveable { mutableStateOf(false) }
    val smoother =
        remember(progress.startedAtMillis, progress.totalCount) { RemainingTimeSmoother() }
    var smoothedRemaining by remember(smoother) { mutableStateOf<Long?>(null) }
    val now by
        produceState(System.currentTimeMillis(), progress) {
            while (true) {
                value = System.currentTimeMillis()
                delay(1_000)
            }
        }
    LaunchedEffect(
        now,
        progress,
        activeStages,
        estimateData,
        queuePaused,
        waitingForModel,
        smoother,
    ) {
        smoothedRemaining =
            if (queuePaused || waitingForModel) {
                smoother.reset()
                null
            } else {
                val estimate =
                    estimateData
                        ?.takeIf { it.items.size == progress.remainingCount }
                        ?.let {
                            withContext(Dispatchers.Default) {
                                estimateIndexingRemaining(
                                    it.items,
                                    it.samples,
                                    progress.averageItemDurationMillis,
                                    now,
                                )
                            }
                        }
                        ?: progress.estimatedRemainingMillis(
                            now,
                            activeStages.map { it.startedAtMillis },
                        )
                smoother.update(now, estimate)
            }
    }
    Card(modifier) {
        Column(
            modifier = Modifier.padding(AppSpacing.section),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.element),
        ) {
            Text(
                stringResource(R.string.history_filter_indexing),
                style = MaterialTheme.typography.labelLarge,
            )
            Text(
                stringResource(
                    R.string.indexing_progress_title,
                    progress.processedCount,
                    progress.totalCount,
                ),
                style = MaterialTheme.typography.titleMedium,
            )
            LinearProgressIndicator(
                progress = { progress.fraction },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.inversePrimary,
            )
            Text(
                stringResource(
                    R.string.indexing_progress_elapsed,
                    formatDuration(progress.elapsedMillis(now)),
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (queuePaused || !waitingForModel)
                Text(
                    text =
                        if (queuePaused) {
                            stringResource(R.string.indexing_progress_paused)
                        } else {
                            smoothedRemaining?.let { remaining ->
                                stringResource(
                                    R.string.indexing_progress_remaining,
                                    formatDuration(remaining),
                                )
                            }
                                ?: stringResource(
                                    if (progress.processedCount == 0)
                                        R.string.indexing_progress_estimating
                                    else R.string.indexing_progress_estimate_unavailable
                                )
                        },
                    style = MaterialTheme.typography.bodyMedium,
                )
            if (waitingForModel) {
                Text(
                    text = stringResource(R.string.indexing_waiting_for_model),
                    modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Button(onClick = onOpenModelSettings, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.indexing_open_model_settings))
                }
            }
            if (progress.failedCount > 0) {
                Text(
                    stringResource(R.string.indexing_progress_failed, progress.failedCount),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            OutlinedButton(
                onClick = if (queuePaused) onResumeQueue else onPauseQueue,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    stringResource(
                        if (queuePaused) R.string.indexing_resume else R.string.indexing_pause
                    )
                )
            }
            OutlinedButton(
                onClick = onCancelQueue,
                colors =
                    ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.indexing_cancel))
            }
            TextButton(
                onClick = { filesExpanded = !filesExpanded },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    stringResource(R.string.indexing_active_files, activeStages.size),
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector =
                        if (filesExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription =
                        stringResource(
                            if (filesExpanded) R.string.indexing_active_files_hide
                            else R.string.indexing_active_files_show
                        ),
                )
            }
            AnimatedExpander(expanded = filesExpanded) {
                if (activeStages.isEmpty()) {
                    Text(
                        stringResource(R.string.indexing_active_files_empty),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.element),
                    ) {
                        activeStages
                            .sortedBy { it.memeId }
                            .forEach { active ->
                                Column {
                                    Text(
                                        active.fileName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        stringResource(
                                            when (active.stage) {
                                                IndexingStage.Ocr -> R.string.indexing_stage_ocr
                                                IndexingStage.PreparingAudio ->
                                                    R.string.indexing_stage_preparing_audio
                                                IndexingStage.ExtractingAudio ->
                                                    R.string.indexing_stage_extracting_audio
                                                IndexingStage.RecognizingSpeech ->
                                                    R.string.indexing_stage_recognizing_speech
                                                IndexingStage.IndexingText ->
                                                    R.string.indexing_stage_indexing_text
                                            }
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                    }
            }
        }
    }
}

@Composable
private fun IndexingRunCard(run: MediaIndexingRun, modifier: Modifier = Modifier) {
    val now by
        produceState(System.currentTimeMillis(), run) {
            while (run.isActive) {
                value = System.currentTimeMillis()
                delay(1_000)
            }
        }
    val endedAtMillis = run.finishedAtMillis ?: now
    Card(modifier) {
        Column(
            modifier = Modifier.padding(AppSpacing.section),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.caption),
        ) {
            Text(
                stringResource(R.string.history_filter_indexing),
                style = MaterialTheme.typography.labelLarge,
            )
            Text(
                text =
                    when {
                        run.isActive -> {
                            stringResource(R.string.indexing_history_running)
                        }

                        run.isCancelled -> stringResource(R.string.indexing_history_cancelled)
                        else -> {
                            stringResource(R.string.indexing_history_completed)
                        }
                    },
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                stringResource(
                    R.string.indexing_history_started,
                    DateFormat.getDateTimeInstance().format(Date(run.startedAtMillis)),
                ),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                stringResource(
                    R.string.indexing_history_result,
                    run.processedCount,
                    run.totalCount,
                    run.failedCount,
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                stringResource(
                    R.string.indexing_history_duration,
                    formatDuration(run.elapsedMillis(endedAtMillis)),
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun formatDuration(milliseconds: Long): String {
    val seconds = (milliseconds.coerceAtLeast(0) / 1_000).toInt()
    return when {
        seconds < 60 -> stringResource(R.string.indexing_duration_seconds, seconds)
        seconds < 3_600 ->
            stringResource(R.string.indexing_duration_minutes_seconds, seconds / 60, seconds % 60)

        else ->
            stringResource(
                R.string.indexing_duration_hours_minutes,
                seconds / 3_600,
                (seconds % 3_600) / 60,
            )
    }
}

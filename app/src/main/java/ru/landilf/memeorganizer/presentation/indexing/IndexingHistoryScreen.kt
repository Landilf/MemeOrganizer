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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import java.text.DateFormat
import java.util.Date
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.data.indexing.ActiveIndexingStage
import ru.landilf.memeorganizer.data.indexing.IndexingEstimateData
import ru.landilf.memeorganizer.data.update.UpdateHistoryEntry
import ru.landilf.memeorganizer.data.update.UpdateHistoryResult
import ru.landilf.memeorganizer.data.update.UpdateKind
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingProgress
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingRun
import ru.landilf.memeorganizer.presentation.common.AppCircularProgressIndicator as CircularProgressIndicator
import ru.landilf.memeorganizer.presentation.common.BackButton
import ru.landilf.memeorganizer.presentation.common.ConfirmationDialog
import ru.landilf.memeorganizer.presentation.common.EmptyState
import ru.landilf.memeorganizer.presentation.theme.AppSpacing
import ru.landilf.memeorganizer.presentation.theme.appTopBarColors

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
                colors = appTopBarColors(),
                title = { Text(stringResource(R.string.indexing_history_title)) },
                navigationIcon = { BackButton(onBack) },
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
                            progress.let { current ->
                                item(key = "active-progress") {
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
                                            Modifier.animateItem()
                                                .fillMaxWidth()
                                                .padding(
                                                    horizontal = AppSpacing.subsection,
                                                    vertical = AppSpacing.element,
                                                ),
                                    )
                                }
                            }
                        items(visibleEntries, key = { it.key }) { entry ->
                            val modifier =
                                Modifier.animateItem()
                                    .fillMaxWidth()
                                    .padding(horizontal = AppSpacing.subsection)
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
private fun IndexingRunCard(run: MediaIndexingRun, modifier: Modifier = Modifier) {
    val now by
        produceState(System.currentTimeMillis(), run) {
            while (run.isActive) {
                value = System.currentTimeMillis()
                delay(1.seconds)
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
internal fun formatDuration(milliseconds: Long): String {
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

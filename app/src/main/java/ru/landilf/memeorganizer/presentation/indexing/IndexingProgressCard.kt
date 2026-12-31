package ru.landilf.memeorganizer.presentation.indexing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.data.indexing.ActiveIndexingStage
import ru.landilf.memeorganizer.data.indexing.IndexingEstimateData
import ru.landilf.memeorganizer.data.indexing.IndexingStage
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingProgress
import ru.landilf.memeorganizer.domain.model.ml.estimateIndexingRemaining
import ru.landilf.memeorganizer.presentation.common.AnimatedExpander
import ru.landilf.memeorganizer.presentation.common.AnimatedSection
import ru.landilf.memeorganizer.presentation.common.AppLinearProgressIndicator as LinearProgressIndicator
import ru.landilf.memeorganizer.presentation.common.ButtonLabel
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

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
                delay(1.seconds)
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
            AnimatedSection(AppSpacing.element) {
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
                        ButtonLabel(stringResource(R.string.indexing_open_model_settings))
                    }
                }
                if (progress.failedCount > 0) {
                    Text(
                        stringResource(R.string.indexing_progress_failed, progress.failedCount),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            OutlinedButton(
                onClick = if (queuePaused) onResumeQueue else onPauseQueue,
                modifier = Modifier.fillMaxWidth(),
            ) {
                ButtonLabel(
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
                ButtonLabel(stringResource(R.string.indexing_cancel))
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

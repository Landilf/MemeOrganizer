package ru.landilf.memeorganizer.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.presentation.common.ButtonLabel
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

@Composable
internal fun IndexingPausedBanner(
    waitingForModel: Boolean,
    onOpenModelSettings: () -> Unit,
    onIndexingHistoryClick: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = AppSpacing.section, vertical = AppSpacing.element)) {
            Text(
                text =
                    if (waitingForModel) stringResource(R.string.indexing_waiting_for_model)
                    else
                        stringResource(
                            R.string.indexing_paused_hint,
                            stringResource(R.string.indexing_resume),
                        ),
                style = MaterialTheme.typography.bodyMedium,
                color =
                    if (waitingForModel) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = if (waitingForModel) onOpenModelSettings else onIndexingHistoryClick,
                modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.element),
            ) {
                ButtonLabel(
                    stringResource(
                        if (waitingForModel) R.string.indexing_open_model_settings
                        else R.string.indexing_history_open
                    )
                )
            }
        }
    }
}

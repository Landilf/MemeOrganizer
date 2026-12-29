package ru.landilf.memeorganizer.presentation.common

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingStatus

@Composable
fun MediaIndexingBadge(
    status: MediaIndexingStatus?,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    var showDescription by remember { mutableStateOf(false) }
    val appearance =
        when (status) {
            null ->
                IndexingBadgeAppearance(
                    label = R.string.indexing_status_unprocessed,
                    icon = Icons.Default.Schedule,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                )

            MediaIndexingStatus.Pending ->
                IndexingBadgeAppearance(
                    label = R.string.indexing_status_pending,
                    icon = Icons.Default.Schedule,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                )

            MediaIndexingStatus.Running ->
                IndexingBadgeAppearance(
                    label = R.string.indexing_status_running,
                    icon = Icons.Default.Schedule,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )

            MediaIndexingStatus.Partial ->
                IndexingBadgeAppearance(
                    label = R.string.indexing_status_partial,
                    icon = Icons.Default.CheckCircle,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )

            MediaIndexingStatus.Failed ->
                IndexingBadgeAppearance(
                    label = R.string.indexing_status_failed,
                    icon = Icons.Default.Error,
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                )

            MediaIndexingStatus.Outdated ->
                IndexingBadgeAppearance(
                    label = R.string.indexing_status_outdated,
                    icon = Icons.Default.History,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                )

            MediaIndexingStatus.VersionUnknown ->
                IndexingBadgeAppearance(
                    label = R.string.indexing_status_version_unknown,
                    icon = Icons.AutoMirrored.Filled.HelpOutline,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                )

            MediaIndexingStatus.Done -> null
        } ?: return

    val description =
        when (status) {
            null -> R.string.indexing_status_unprocessed_description
            MediaIndexingStatus.Pending -> R.string.indexing_status_pending_description
            MediaIndexingStatus.Running -> R.string.indexing_status_running_description
            MediaIndexingStatus.Partial -> R.string.indexing_status_partial_description
            MediaIndexingStatus.Outdated -> R.string.indexing_status_outdated_description
            MediaIndexingStatus.VersionUnknown ->
                R.string.indexing_status_version_unknown_description
            MediaIndexingStatus.Failed -> R.string.indexing_status_failed_description
            MediaIndexingStatus.Done -> null
        }
    if (showDescription && description != null) {
        AlertDialog(
            onDismissRequest = { showDescription = false },
            title = { Text(stringResource(appearance.label)) },
            text = { Text(stringResource(description)) },
            confirmButton = {
                TextButton(onClick = { showDescription = false }) {
                    ButtonLabel(stringResource(R.string.ok_button))
                }
            },
        )
    }
    Surface(
        modifier =
            modifier.combinedClickable(
                onClick = onClick ?: { showDescription = true },
                onLongClick = onLongClick,
            ),
        color = appearance.containerColor,
        contentColor = appearance.contentColor,
        shape = MaterialTheme.shapes.small,
    ) {
        if (status == MediaIndexingStatus.Failed) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = appearance.icon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(appearance.label),
                    modifier = Modifier.padding(start = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        } else {
            Icon(
                imageVector = appearance.icon,
                contentDescription = stringResource(appearance.label),
                modifier = Modifier.padding(4.dp).size(16.dp),
            )
        }
    }
}

private data class IndexingBadgeAppearance(
    val label: Int,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val containerColor: androidx.compose.ui.graphics.Color,
    val contentColor: androidx.compose.ui.graphics.Color,
)

package ru.landilf.memeorganizer.presentation.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.ml.MediaIndexingStatus

@Composable
fun MediaIndexingBadge(
    status: MediaIndexingStatus?,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val appearance = when (status) {
        null -> IndexingBadgeAppearance(
            label = R.string.indexing_status_unprocessed,
            icon = Icons.Default.Schedule,
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
        )

        MediaIndexingStatus.Pending -> IndexingBadgeAppearance(
            label = R.string.indexing_status_pending,
            icon = Icons.Default.Schedule,
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
        )

        MediaIndexingStatus.Running -> IndexingBadgeAppearance(
            label = R.string.indexing_status_running,
            icon = Icons.Default.Schedule,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        )

        MediaIndexingStatus.Partial -> IndexingBadgeAppearance(
            label = R.string.indexing_status_partial,
            icon = Icons.Default.CheckCircle,
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
        )

        MediaIndexingStatus.Failed -> IndexingBadgeAppearance(
            label = R.string.indexing_status_failed,
            icon = Icons.Default.Error,
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer
        )

        MediaIndexingStatus.Done -> null
    } ?: return

    Surface(
        modifier = modifier.then(
            if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)
        ),
        color = appearance.containerColor,
        contentColor = appearance.contentColor,
        shape = MaterialTheme.shapes.small
    ) {
        if (status == MediaIndexingStatus.Failed) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = appearance.icon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = stringResource(appearance.label),
                    modifier = Modifier.padding(start = 4.dp),
                    style = MaterialTheme.typography.labelSmall
                )
            }
        } else {
            Icon(
                imageVector = appearance.icon,
                contentDescription = stringResource(appearance.label),
                modifier = Modifier.padding(4.dp).size(16.dp)
            )
        }
    }
}

private data class IndexingBadgeAppearance(
    val label: Int,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val containerColor: androidx.compose.ui.graphics.Color,
    val contentColor: androidx.compose.ui.graphics.Color
)

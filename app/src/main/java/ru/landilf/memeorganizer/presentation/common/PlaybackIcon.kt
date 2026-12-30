package ru.landilf.memeorganizer.presentation.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun PlaybackIcon(
    playing: Boolean,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    Icon(
        imageVector = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
        contentDescription = contentDescription,
        tint = MaterialTheme.colorScheme.primary,
        modifier = modifier.background(viewerPanelColor, CircleShape).padding(4.dp),
    )
}

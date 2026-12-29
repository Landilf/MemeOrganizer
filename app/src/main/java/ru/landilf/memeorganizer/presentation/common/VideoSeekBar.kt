package ru.landilf.memeorganizer.presentation.common

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.landilf.memeorganizer.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VideoSeekBar(
    modifier: Modifier,
    position: Int,
    duration: Int,
    seekAvailable: Boolean,
    sliderInteractions: MutableInteractionSource,
    onScrub: (Float) -> Unit,
    onSeek: () -> Unit,
) {
    val sliderColors =
        SliderDefaults.colors(
            activeTrackColor = MaterialTheme.colorScheme.primary,
            inactiveTrackColor = MaterialTheme.colorScheme.inversePrimary,
            disabledActiveTrackColor = MaterialTheme.colorScheme.primary,
            disabledInactiveTrackColor = MaterialTheme.colorScheme.inversePrimary,
        )
    Row(
        modifier
            .padding(bottom = 80.dp)
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.65f))
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val progress = rememberSliderState()
        progress.value = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
        Slider(
            state = progress,
            onValueChange = onScrub,
            onValueChangeFinished = onSeek,
            modifier = Modifier.weight(1f),
            enabled = duration > 0 && seekAvailable,
            interactionSource = sliderInteractions,
            thumb = {
                Box(Modifier.size(20.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
            },
            track = { sliderState ->
                SliderDefaults.Track(
                    sliderState = sliderState,
                    modifier = Modifier.height(10.dp),
                    enabled = duration > 0 && seekAvailable,
                    colors = sliderColors,
                    thumbTrackGapSize = 0.dp,
                )
            },
        )
        Text(
            stringResource(R.string.video_position, position / 60000, position / 1000 % 60),
            color = Color.White,
        )
    }
}

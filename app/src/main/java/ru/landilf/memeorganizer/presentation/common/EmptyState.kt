package ru.landilf.memeorganizer.presentation.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

@Composable
fun EmptyState(
    message: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.padding(horizontal = AppSpacing.element),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.caption),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(message, style = style, textAlign = TextAlign.Center)
            if (supportingText != null) {
                Text(
                    supportingText,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

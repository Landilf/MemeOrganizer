package ru.landilf.memeorganizer.presentation.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ru.landilf.memeorganizer.presentation.theme.AppSpacing
import ru.landilf.memeorganizer.presentation.theme.RadioOutline

@Composable
fun SettingsButtonLabel(text: String) {
    Text(text, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
}

@Composable
fun SettingsSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, style = MaterialTheme.typography.titleMedium)
}

@Composable
fun SettingsSubsectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, style = MaterialTheme.typography.titleSmall)
}

@Composable
fun SettingsDescription(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun SettingsCaption(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, style = MaterialTheme.typography.bodySmall)
}

@Composable
fun <T> SettingsRadioGroup(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Column(
        modifier = modifier.selectableGroup().padding(top = AppSpacing.caption),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.element),
    ) {
        options.forEach { option ->
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .selectable(
                            selected = selected == option,
                            enabled = enabled,
                            role = Role.RadioButton,
                            onClick = { onSelect(option) },
                        ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.size(20.dp)
                            .background(
                                color =
                                    MaterialTheme.colorScheme.inversePrimary.copy(
                                        alpha = if (enabled) 1f else 0.38f
                                    ),
                                shape = CircleShape,
                            )
                    )
                    RadioButton(
                        selected = selected == option,
                        onClick = null,
                        enabled = enabled,
                        colors = RadioButtonDefaults.colors(unselectedColor = RadioOutline),
                    )
                }
                Text(
                    text = label(option),
                    modifier = Modifier.padding(start = AppSpacing.element),
                    style = MaterialTheme.typography.bodyLarge,
                    color =
                        if (enabled) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                )
            }
        }
    }
}

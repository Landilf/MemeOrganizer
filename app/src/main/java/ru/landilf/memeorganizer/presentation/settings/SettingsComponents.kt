package ru.landilf.memeorganizer.presentation.settings

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.presentation.common.AnimatedExpander
import ru.landilf.memeorganizer.presentation.common.AppLinearProgressIndicator
import ru.landilf.memeorganizer.presentation.common.AppSwitch
import ru.landilf.memeorganizer.presentation.common.ButtonLabel
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

@Composable
internal fun SettingsProgress(visible: Boolean) {
    Box(Modifier.fillMaxWidth().height(AppSpacing.caption)) {
        AnimatedExpander(visible) { AppLinearProgressIndicator(Modifier.fillMaxWidth()) }
    }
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
fun SettingsDescription(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
) {
    Text(text, modifier = modifier, style = MaterialTheme.typography.bodyMedium, color = color)
}

@Composable
fun SettingsCaption(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, style = MaterialTheme.typography.bodySmall)
}

@Composable
internal fun SettingsSectionDivider() {
    HorizontalDivider(Modifier.padding(vertical = AppSpacing.section))
}

@Composable
internal fun SettingsSwitchRow(
    label: String,
    checked: Boolean?,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.element),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier =
                if (checked == null) Modifier.weight(1f)
                else Modifier.weight(1f).clearAndSetSemantics {},
            style = MaterialTheme.typography.bodyLarge,
        )
        if (checked == null) {
            // Reserve the Material switch and its touch target until the stored value is known.
            Spacer(Modifier.size(width = 52.dp, height = 48.dp))
        } else {
            AppSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.semantics { contentDescription = label },
            )
        }
    }
}

@Composable
internal fun SettingsInfoRow(
    title: String,
    value: String,
    caption: String? = null,
    action: @Composable () -> Unit = {},
) {
    HorizontalDivider(Modifier.padding(vertical = AppSpacing.element))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.element),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            SettingsSubsectionTitle(title)
            SettingsDescription(value)
        }
        action()
    }
    if (caption != null) SettingsCaption(caption, Modifier.padding(top = AppSpacing.caption))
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
                        colors =
                            RadioButtonDefaults.colors(
                                unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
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

@Composable
internal fun OpenFolderButton(location: String?, enabled: Boolean = true) {
    val context = LocalContext.current
    fun showError() {
        Toast.makeText(context, R.string.settings_open_folder_error, Toast.LENGTH_LONG).show()
    }
    OutlinedButton(
        onClick = {
            if (location != null) {
                try {
                    context.startActivity(openFolderIntent(location))
                } catch (_: ActivityNotFoundException) {
                    showError()
                } catch (_: SecurityException) {
                    showError()
                } catch (_: IllegalArgumentException) {
                    showError()
                }
            }
        },
        enabled = enabled && location != null,
        modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.element),
    ) {
        ButtonLabel(stringResource(R.string.settings_open_folder))
    }
}

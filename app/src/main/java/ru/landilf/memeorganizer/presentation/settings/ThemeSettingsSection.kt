package ru.landilf.memeorganizer.presentation.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.settings.ThemeMode

@Composable
fun ThemeSettingsSection(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    SettingsSectionTitle(stringResource(R.string.settings_theme_title))
    SettingsRadioGroup(
        options = ThemeMode.entries,
        selected = selected,
        onSelect = onSelect,
        label = { mode ->
            stringResource(
                when (mode) {
                    ThemeMode.System -> R.string.settings_theme_system
                    ThemeMode.Light -> R.string.settings_theme_light
                    ThemeMode.Dark -> R.string.settings_theme_dark
                }
            )
        },
    )
}

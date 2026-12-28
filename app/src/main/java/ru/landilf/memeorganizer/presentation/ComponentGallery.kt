package ru.landilf.memeorganizer.presentation

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.presentation.common.AppLinearProgressIndicator as LinearProgressIndicator
import ru.landilf.memeorganizer.presentation.common.BackButton
import ru.landilf.memeorganizer.presentation.common.ButtonLabel
import ru.landilf.memeorganizer.presentation.settings.SettingsDescription
import ru.landilf.memeorganizer.presentation.settings.SettingsInfoRow
import ru.landilf.memeorganizer.presentation.settings.SettingsRadioGroup
import ru.landilf.memeorganizer.presentation.settings.SettingsSectionTitle
import ru.landilf.memeorganizer.presentation.settings.SettingsSwitchRow
import ru.landilf.memeorganizer.presentation.theme.AppSpacing
import ru.landilf.memeorganizer.presentation.theme.MemeOrganizerTheme
import ru.landilf.memeorganizer.presentation.theme.ThemeTransition
import ru.landilf.memeorganizer.presentation.theme.appTopBarColors
import ru.landilf.memeorganizer.presentation.theme.rememberThemeTransitionState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComponentGallery(
    initialDark: Boolean,
    developerModeEnabled: Boolean,
    onBack: () -> Unit,
    onEnableDeveloperMode: () -> Unit,
) {
    var dark by rememberSaveable { mutableStateOf(initialDark) }
    var text by rememberSaveable { mutableStateOf("") }
    var checked by rememberSaveable { mutableStateOf(true) }
    var selected by rememberSaveable { mutableStateOf(true) }
    var tagTapCount by rememberSaveable { mutableIntStateOf(0) }
    val context = LocalContext.current
    val transition = rememberThemeTransitionState()
    MemeOrganizerTheme(darkTheme = dark) {
        ThemeTransition(transition, dark) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        colors = appTopBarColors(),
                        title = {},
                        navigationIcon = { BackButton(onBack) },
                    )
                }
            ) { padding ->
                Column(
                    modifier =
                        Modifier.fillMaxSize()
                            .padding(padding)
                            .verticalScroll(rememberScrollState())
                            .padding(AppSpacing.screen),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.section),
                ) {
                    SettingsSwitchRow(
                        label = stringResource(R.string.theme_preview_dark_theme),
                        checked = dark,
                        onCheckedChange = { target ->
                            transition.change(dark, target) { dark = target }
                        },
                    )
                    Text(
                        stringResource(R.string.theme_preview_title),
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    Text(
                        stringResource(R.string.theme_preview_body),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    SettingsSample()
                    Button(onClick = {}) {
                        ButtonLabel(stringResource(R.string.theme_preview_primary_button))
                    }
                    OutlinedButton(onClick = {}) {
                        ButtonLabel(stringResource(R.string.theme_preview_secondary_button))
                    }
                    TextButton(onClick = {}) {
                        ButtonLabel(stringResource(R.string.theme_preview_text_button))
                    }
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text(stringResource(R.string.theme_preview_text_field)) },
                    )
                    FilterChip(
                        selected = selected,
                        onClick = {
                            selected = !selected
                            tagTapCount++
                            if (tagTapCount >= 5) {
                                tagTapCount = 0
                                val message =
                                    if (developerModeEnabled) {
                                        R.string.developer_mode_already_enabled
                                    } else {
                                        onEnableDeveloperMode()
                                        R.string.developer_mode_enabled
                                    }
                                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                            }
                        },
                        label = { Text(stringResource(R.string.theme_preview_tag)) },
                    )
                    Card {
                        Column(Modifier.padding(AppSpacing.section)) {
                            SettingsSectionTitle(stringResource(R.string.theme_preview_card))
                            SettingsDescription(
                                stringResource(R.string.theme_preview_card_description),
                                Modifier.padding(top = AppSpacing.caption),
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = checked, onCheckedChange = { checked = it })
                        Text(
                            stringResource(R.string.theme_preview_checkbox),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    LinearProgressIndicator(progress = { 0.6f }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun SettingsSample() {
    val options = listOf(R.string.theme_preview_option_first, R.string.theme_preview_option_second)
    var selected by rememberSaveable { mutableIntStateOf(0) }
    Column {
        SettingsSectionTitle(stringResource(R.string.theme_preview_section))
        SettingsRadioGroup(
            options = options.indices.toList(),
            selected = selected,
            onSelect = { selected = it },
            label = { stringResource(options[it]) },
        )
        SettingsInfoRow(
            title = stringResource(R.string.theme_preview_selection),
            value = stringResource(options[selected]),
            caption = stringResource(R.string.theme_preview_caption),
        ) {
            TextButton(onClick = { selected = 0 }, enabled = selected != 0) {
                ButtonLabel(stringResource(R.string.theme_preview_reset))
            }
        }
    }
}

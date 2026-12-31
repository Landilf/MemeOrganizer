package ru.landilf.memeorganizer.presentation.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.settings.AppSettings
import ru.landilf.memeorganizer.presentation.common.AnimatedSection
import ru.landilf.memeorganizer.presentation.common.ButtonLabel
import ru.landilf.memeorganizer.presentation.common.ConfirmationDialog
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

@Composable
internal fun ImportSettings(settings: AppSettings, vm: AppSettingsViewModel) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    SettingsSectionTitle(stringResource(R.string.settings_import))
    SettingsSwitchRow(
        stringResource(R.string.originals_after_import),
        settings.deleteOriginals,
        { if (it) confirm = true else vm.setDeleteOriginals(false) },
    )
    SettingsDescription(stringResource(R.string.originals_note))
    if (confirm)
        ConfirmationDialog(
            title = R.string.originals_after_import,
            message = R.string.originals_warning,
            confirmLabel = R.string.dialog_continue,
            onConfirm = {
                confirm = false
                vm.setDeleteOriginals(true)
            },
            onDismiss = { confirm = false },
        )
}

@Composable
internal fun MediaStorageSettings(
    settings: AppSettings,
    vm: AppSettingsViewModel,
    onTrash: () -> Unit,
    onOriginals: () -> Unit,
) {
    var shorter by rememberSaveable { mutableStateOf<Int?>(null) }
    SettingsSectionTitle(stringResource(R.string.trash_title))
    SettingsSwitchRow(stringResource(R.string.trash_use), settings.useTrash, vm::setUseTrash)
    AnimatedSection {
        SettingsDescription(
            stringResource(if (settings.useTrash) R.string.trash_note else R.string.trash_off)
        )
        if (settings.useTrash) {
            SettingsSubsectionTitle(stringResource(R.string.trash_retention))
            SettingsRadioGroup(
                options = listOf(7, 14, 30, 0),
                selected = settings.trashDays,
                onSelect = { days ->
                    if (days > 0 && (settings.trashDays == 0 || days < settings.trashDays))
                        shorter = days
                    else vm.setTrashDays(days)
                },
                label = {
                    if (it == 0) stringResource(R.string.trash_never)
                    else stringResource(R.string.trash_days, it)
                },
            )
        }
    }
    shorter?.let { days ->
        ConfirmationDialog(
            title = R.string.trash_retention,
            message = R.string.trash_shorter,
            confirmLabel = R.string.dialog_continue,
            onConfirm = {
                shorter = null
                vm.setTrashDays(days)
            },
            onDismiss = { shorter = null },
        )
    }
    OutlinedButton(
        onClick = onTrash,
        modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.subsection),
    ) {
        ButtonLabel(stringResource(R.string.trash_open))
    }
    SettingsSectionDivider()
    SettingsSectionTitle(stringResource(R.string.originals_title))
    SettingsDescription(stringResource(R.string.originals_description))
    OutlinedButton(
        onClick = onOriginals,
        modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.subsection),
    ) {
        ButtonLabel(stringResource(R.string.originals_scan))
    }
    SettingsSectionDivider()
}

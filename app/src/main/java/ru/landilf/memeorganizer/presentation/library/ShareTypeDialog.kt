package ru.landilf.memeorganizer.presentation.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import java.io.IOException
import kotlinx.coroutines.launch
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.meme.MemeMediaType
import ru.landilf.memeorganizer.presentation.common.ButtonLabel
import ru.landilf.memeorganizer.presentation.settings.SettingsDescription
import ru.landilf.memeorganizer.presentation.settings.SettingsSwitchRow

@Composable
internal fun ShareTypeDialog(
    label: String,
    initial: Set<MemeMediaType>,
    current: MemeMediaType,
    acceptsMedia: Boolean,
    acceptsFiles: Boolean,
    onDismiss: () -> Unit,
    onSave: suspend (Set<MemeMediaType>) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf(initial.map { it.name }) }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (!acceptsFiles) {
                    SettingsDescription(stringResource(R.string.library_share_media_only))
                } else {
                    SettingsDescription(stringResource(R.string.library_share_types))
                    for (type in MemeMediaType.entries) {
                        val title =
                            when (type) {
                                MemeMediaType.Image -> R.string.library_share_images
                                MemeMediaType.Gif -> R.string.library_share_gif
                                MemeMediaType.Video -> R.string.media_video_description
                            }
                        if (!acceptsMedia && type == current) {
                            SettingsDescription(stringResource(R.string.library_share_files_only))
                        } else {
                            SettingsSwitchRow(
                                stringResource(title),
                                type.name in draft,
                                { checked ->
                                    if (!saving)
                                        draft =
                                            if (checked) draft + type.name else draft - type.name
                                },
                            )
                        }
                    }
                    if (failed)
                        Text(
                            stringResource(R.string.library_share_save_error),
                            color = MaterialTheme.colorScheme.error,
                        )
                }
            }
        },
        confirmButton = {
            if (!acceptsFiles) {
                TextButton(onClick = onDismiss) { ButtonLabel(stringResource(R.string.ok_button)) }
            } else {
                TextButton(
                    enabled = !saving,
                    onClick = {
                        saving = true
                        failed = false
                        scope.launch {
                            try {
                                onSave(
                                    MemeMediaType.entries.filterTo(mutableSetOf()) {
                                        it.name in draft
                                    }
                                )
                            } catch (_: IOException) {
                                failed = true
                            } finally {
                                saving = false
                            }
                        }
                    },
                ) {
                    ButtonLabel(stringResource(R.string.edit_save))
                }
            }
        },
        dismissButton = {
            if (acceptsFiles)
                TextButton(enabled = !saving, onClick = onDismiss) {
                    ButtonLabel(stringResource(R.string.cancel_button))
                }
        },
    )
}

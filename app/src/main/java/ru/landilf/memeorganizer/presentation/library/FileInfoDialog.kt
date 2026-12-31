package ru.landilf.memeorganizer.presentation.library

import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import java.io.File
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.presentation.common.OperationDialog
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

@Composable
internal fun FileInfoDialog(meme: Meme, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val bytes by
        produceState<Long?>(null, meme.storedFileName) {
            value =
                withContext(Dispatchers.IO) {
                    val file = File(context.filesDir, "memes/${meme.storedFileName}")
                    if (file.isFile) file.length() else null
                }
        }
    val date =
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withZone(ZoneId.systemDefault())
    OperationDialog(
        title = stringResource(R.string.library_file_info),
        busy = false,
        onCancel = null,
        onDismiss = onDismiss,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.subsection),
        ) {
            FileInfoField(R.string.library_file_name, meme.fileName)
            FileInfoField(
                R.string.library_file_size,
                bytes?.let { Formatter.formatFileSize(context, it) }
                    ?: stringResource(R.string.library_info_missing),
            )
            FileInfoField(R.string.library_file_type, meme.mimeType)
            FileInfoField(R.string.library_file_added, date.format(meme.addedAt))
            FileInfoField(R.string.library_file_usage, meme.usageCount.toString())
            meme.lastUsedAt?.let { FileInfoField(R.string.library_file_last_used, date.format(it)) }
        }
    }
}

@Composable
private fun FileInfoField(@androidx.annotation.StringRes label: Int, value: String) {
    Column {
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

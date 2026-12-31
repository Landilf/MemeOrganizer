package ru.landilf.memeorganizer.presentation

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable

@Composable
internal fun rememberLibraryFilePicker(onFilesSelected: (List<String>) -> Unit): () -> Unit {
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) onFilesSelected(uris.map { it.toString() })
        }
    return { picker.launch(arrayOf("image/*", "video/*")) }
}

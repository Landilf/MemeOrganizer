package ru.landilf.memeorganizer.presentation.library

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.meme.Meme

@Composable
internal fun rememberMemeExport(memes: List<Meme>, viewModel: LibraryViewModel): (Meme) -> Unit {
    val context = LocalContext.current
    var pendingExportId by rememberSaveable { mutableStateOf<Long?>(null) }
    val exportLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) {
            destination ->
            val meme = pendingExportId?.let { id -> memes.firstOrNull { it.id == id } }
            pendingExportId = null
            if (destination != null && meme != null) {
                viewModel.exportMeme(
                    meme = meme,
                    destination = destination,
                    onSuccess = {
                        Toast.makeText(context, R.string.library_export_success, Toast.LENGTH_SHORT)
                            .show()
                    },
                    onFailure = {
                        Toast.makeText(context, R.string.library_export_error, Toast.LENGTH_SHORT)
                            .show()
                    },
                )
            }
        }
    return { meme ->
        pendingExportId = meme.id
        exportLauncher.launch(meme.fileName)
    }
}

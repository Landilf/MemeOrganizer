package ru.landilf.memeorganizer.presentation.library

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.core.logging.AppLogger
import ru.landilf.memeorganizer.domain.model.meme.Meme

@Composable
internal fun viewerShareActions(
    memes: List<Meme>,
    viewModel: LibraryViewModel,
    hasShownMedia: Boolean,
    sharingId: Long?,
    setSharingId: (Long?) -> Unit,
    onShare: (Meme) -> Unit,
): (Meme, Boolean) -> Unit {
    val context = LocalContext.current

    fun share(meme: Meme, asFile: Boolean = false, target: ShareTarget? = null) {
        shareMeme(context, meme, asFile, target)
            .onSuccess {
                setSharingId(null)
                if (target != null) viewModel.recordShareTarget(target.component.packageName)
                viewModel.markMemeUsed(meme.id)
                onShare(meme)
            }
            .onFailure { error ->
                AppLogger.app { "media.share.failed type=${error.javaClass.simpleName}" }
                val message =
                    if (target == null) R.string.library_share_error
                    else R.string.library_share_target_error
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
    }

    sharingId?.let { id ->
        val selected = memes.firstOrNull { it.id == id }
        if (selected != null) {
            ShareMenu(
                meme = selected,
                loadPreferences = viewModel::sharePreferences,
                saveTypes = viewModel::saveShareTypes,
                saveAction = viewModel::setShareActionVisible,
                onDismiss = { setSharingId(null) },
                onShare = { target -> share(selected, target = target) },
            )
        } else if (hasShownMedia) {
            LaunchedEffect(id) { setSharingId(null) }
        }
    }

    return { meme, asFile -> share(meme, asFile) }
}

internal fun copyFromViewer(
    context: Context,
    meme: Meme,
    viewModel: LibraryViewModel,
    onCopy: (Meme) -> Unit,
) {
    copyMemeToClipboard(context, meme)
        .onSuccess {
            viewModel.markMemeUsed(meme.id)
            Toast.makeText(context, R.string.library_copy_success, Toast.LENGTH_SHORT).show()
            onCopy(meme)
        }
        .onFailure { error ->
            AppLogger.app { "media.copy.failed type=${error.javaClass.simpleName}" }
            Toast.makeText(context, R.string.library_copy_error, Toast.LENGTH_SHORT).show()
        }
}

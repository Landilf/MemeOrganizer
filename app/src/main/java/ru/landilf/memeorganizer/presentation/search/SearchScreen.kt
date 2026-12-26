package ru.landilf.memeorganizer.presentation.search

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import java.io.File
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.search.MemeSearchResult
import ru.landilf.memeorganizer.presentation.common.AppCircularProgressIndicator as CircularProgressIndicator
import ru.landilf.memeorganizer.presentation.common.BackButton
import ru.landilf.memeorganizer.presentation.common.EmptyState
import ru.landilf.memeorganizer.presentation.common.MediaGrid
import ru.landilf.memeorganizer.presentation.common.MediaThumbnail
import ru.landilf.memeorganizer.presentation.theme.AppSpacing
import ru.landilf.memeorganizer.presentation.theme.appTopBarColors

internal val SearchUiState.preparationMessage: Int?
    get() =
        when {
            modelAvailable || preparing -> null
            error -> R.string.search_error
            else -> R.string.search_model_not_installed
        }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    state: SearchUiState,
    onQueryChanged: (String) -> Unit,
    onBack: () -> Unit,
    onMemeClick: (MemeSearchResult) -> Unit,
) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    fun hideKeyboard() {
        keyboard?.hide()
        focusManager.clearFocus()
    }
    Scaffold(
        topBar = {
            TopAppBar(
                colors = appTopBarColors(),
                title = { Text(stringResource(R.string.search_title)) },
                navigationIcon = {
                    BackButton {
                        hideKeyboard()
                        onBack()
                    }
                },
            )
        }
    ) { padding ->
        val message = state.preparationMessage
        if (message != null) {
            EmptyState(
                message = stringResource(message),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(padding),
            )
            return@Scaffold
        }
        MediaGrid(modifier = Modifier.fillMaxSize().padding(padding)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = onQueryChanged,
                    label = { Text(stringResource(R.string.search_query)) },
                    modifier = Modifier.fillMaxWidth().padding(AppSpacing.subsection),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { hideKeyboard() }),
                )
            }
            if (state.preparing && state.query.isNotBlank())
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        Modifier.fillMaxWidth().padding(AppSpacing.screen),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
            if (state.error)
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        stringResource(R.string.search_error),
                        Modifier.padding(AppSpacing.screen),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            if (
                !state.preparing &&
                    !state.error &&
                    state.query.isNotBlank() &&
                    state.results.isEmpty()
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState(
                        message = stringResource(R.string.search_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.fillMaxWidth().padding(AppSpacing.screen),
                        supportingText =
                            if (state.showProcessingHint) {
                                stringResource(
                                    R.string.search_processing_hint,
                                    stringResource(R.string.navigation_home),
                                    stringResource(R.string.library_reprocess),
                                )
                            } else null,
                    )
                }
            }
            if (!state.preparing)
                items(state.results, key = { it.meme.id }) { result ->
                    MediaThumbnail(
                        uri =
                            Uri.fromFile(
                                File(context.filesDir, "memes/${result.meme.storedFileName}")
                            ),
                        mimeType = result.meme.mimeType,
                        modifier =
                            Modifier.fillMaxWidth().aspectRatio(1f).clickable {
                                hideKeyboard()
                                onMemeClick(result)
                            },
                    )
                }
        }
    }
}

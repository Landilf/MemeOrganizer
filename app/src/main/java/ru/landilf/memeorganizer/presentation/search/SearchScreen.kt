package ru.landilf.memeorganizer.presentation.search

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.unit.dp
import java.io.File
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.search.MemeSearchResult
import ru.landilf.memeorganizer.presentation.common.AppCircularProgressIndicator as CircularProgressIndicator
import ru.landilf.memeorganizer.presentation.common.EmptyState
import ru.landilf.memeorganizer.presentation.common.MediaThumbnail
import ru.landilf.memeorganizer.presentation.theme.AppSpacing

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
                title = { Text(stringResource(R.string.search_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            hideKeyboard()
                            onBack()
                        }
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            stringResource(R.string.back_button),
                        )
                    }
                },
            )
        }
    ) { padding ->
        if (!state.modelAvailable && !state.preparing) {
            EmptyState(
                message = stringResource(R.string.search_model_not_installed),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(padding),
            )
            return@Scaffold
        }
        Box(Modifier.fillMaxSize().padding(padding)) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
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
                    item(
                        span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }
                    ) {
                        Box(
                            Modifier.fillMaxWidth().padding(AppSpacing.screen),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                if (state.error)
                    item(
                        span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }
                    ) {
                        Text(
                            stringResource(R.string.search_error),
                            Modifier.padding(AppSpacing.screen),
                            style = MaterialTheme.typography.bodyLarge,
                        )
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
            if (
                !state.preparing &&
                    !state.error &&
                    state.query.isNotBlank() &&
                    state.results.isEmpty()
            ) {
                EmptyState(
                    message = stringResource(R.string.search_empty),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}

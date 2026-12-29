package ru.landilf.memeorganizer.presentation.search

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import java.io.File
import ru.landilf.memeorganizer.R
import ru.landilf.memeorganizer.domain.model.search.MemeSearchResult
import ru.landilf.memeorganizer.presentation.common.AnimatedExpander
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    state: SearchUiState,
    onQueryChanged: (String) -> Unit,
    historyState: SearchHistoryUiState,
    onConfirmQuery: () -> Unit,
    onRemoveQuery: (String) -> Unit,
    onBack: () -> Unit,
    onMemeClick: (MemeSearchResult) -> Unit,
) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val queryFocus = remember { FocusRequester() }
    var initialFocusPending by rememberSaveable { mutableStateOf(true) }

    var queryFocused by remember { mutableStateOf(false) }
    val keyboardVisible = WindowInsets.isImeVisible
    var keyboardWasVisible by remember { mutableStateOf(false) }
    LaunchedEffect(keyboardVisible) {
        if (keyboardWasVisible && !keyboardVisible && queryFocused) {
            focusManager.clearFocus()
        }
        keyboardWasVisible = keyboardVisible
    }

    fun hideKeyboard() {
        initialFocusPending = false
        keyboard?.hide()
        focusManager.clearFocus()
    }

    fun submitSearch() {
        if (state.query.isBlank()) return
        onConfirmQuery()
        hideKeyboard()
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
        Column(Modifier.fillMaxSize().padding(padding)) {
            LaunchedEffect(lifecycle, state.modelAvailable) {
                if (!state.modelAvailable || !initialFocusPending) return@LaunchedEffect
                // Navigation resumes the destination after its enter transition.
                lifecycle.withResumed {
                    if (initialFocusPending) {
                        initialFocusPending = false
                        queryFocus.requestFocus()
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(AppSpacing.section),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.element),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = onQueryChanged,
                    label = {
                        Text(
                            stringResource(R.string.search_query),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    modifier =
                        Modifier.weight(1f).focusRequester(queryFocus).onFocusChanged {
                            queryFocused = it.isFocused
                            if (it.isFocused) initialFocusPending = false
                        },
                    singleLine = true,
                    trailingIcon = {
                        if (state.query.isNotEmpty()) {
                            IconButton(onClick = { onQueryChanged("") }) {
                                Icon(
                                    Icons.Default.Close,
                                    stringResource(R.string.search_query_clear),
                                )
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submitSearch() }),
                )
                FilledIconButton(
                    onClick = { submitSearch() },
                    enabled = state.query.isNotBlank(),
                    modifier = Modifier.size(48.dp),
                    shape = CircleShape,
                ) {
                    Icon(Icons.Default.Search, stringResource(R.string.search_title))
                }
            }
            AnimatedExpander(historyState.historyError) {
                Text(
                    stringResource(R.string.search_history_error),
                    Modifier.padding(AppSpacing.section),
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (state.query.isBlank()) {
                LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                    items(historyState.recentQueries(state.query), key = { it }) { query ->
                        Row(
                            modifier =
                                Modifier.animateItem()
                                    .fillMaxWidth()
                                    .padding(end = AppSpacing.element),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                query,
                                modifier =
                                    Modifier.weight(1f)
                                        .clickable {
                                            onQueryChanged(query)
                                            onConfirmQuery()
                                            hideKeyboard()
                                        }
                                        .padding(
                                            horizontal = AppSpacing.section,
                                            vertical = AppSpacing.element,
                                        ),
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            IconButton(onClick = { onRemoveQuery(query) }) {
                                Icon(
                                    Icons.Default.Close,
                                    stringResource(R.string.search_history_remove, query),
                                )
                            }
                        }
                    }
                }
                return@Column
            }
            MediaGrid(modifier = Modifier.fillMaxWidth().weight(1f)) {
                if (state.preparing && state.submitted)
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
                    !state.preparing && !state.error && state.submitted && state.results.isEmpty()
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
}

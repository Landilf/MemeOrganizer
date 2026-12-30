package ru.landilf.memeorganizer.presentation

import androidx.compose.animation.EnterExitState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import ru.landilf.memeorganizer.domain.model.meme.Meme
import ru.landilf.memeorganizer.presentation.common.ViewerTransition
import ru.landilf.memeorganizer.presentation.library.LibraryViewModel
import ru.landilf.memeorganizer.presentation.library.LibraryViewer
import ru.landilf.memeorganizer.presentation.search.SearchHistoryViewModel
import ru.landilf.memeorganizer.presentation.search.SearchScreen
import ru.landilf.memeorganizer.presentation.search.SearchViewModel

// Keep the original ranking even if the visible results change during preview.
private class SearchPreview(
    val memeId: Long,
    val searchId: String,
    val rank: Int,
    val impressionAtMs: Long,
    val candidateIds: LongArray,
) : java.io.Serializable

internal fun NavGraphBuilder.searchDestinations(
    navController: NavHostController,
    searchAsYouType: Boolean,
    backFrom: (NavBackStackEntry) -> Boolean,
) {
    screenDestination("search") { entry ->
        val searchViewModel: SearchViewModel = hiltViewModel()
        var preview by rememberSaveable { mutableStateOf<SearchPreview?>(null) }
        LaunchedEffect(entry, preview == null) {
            if (preview == null) {
                entry.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    searchViewModel.keepEncoderReady()
                }
            }
        }
        val historyViewModel: SearchHistoryViewModel = hiltViewModel()
        val historyState by historyViewModel.state.collectAsStateWithLifecycle()
        val searchState by searchViewModel.state.collectAsStateWithLifecycle()
        ViewerTransition(
            preview,
            viewer = { opened ->
                SearchResultViewer(
                    opened,
                    onDeleted = { searchViewModel.removeResults(setOf(it)) },
                    onBack = { preview = null },
                )
            },
        ) {
            SearchScreen(
                canAutoFocus = {
                    preview == null &&
                        navController.currentBackStackEntry === entry &&
                        transition.targetState == EnterExitState.Visible
                },
                state = searchState,
                onQueryChanged = { query -> searchViewModel.updateQuery(query, searchAsYouType) },
                historyState = historyState,
                onConfirmQuery = {
                    searchViewModel.submitQuery()
                    val current = searchViewModel.state.value
                    if (current.submitted) historyViewModel.record(current.query)
                },
                onRemoveQuery = historyViewModel::removeQuery,
                onBack = {
                    if (
                        navController.currentBackStackEntry === entry &&
                            navController.previousBackStackEntry != null
                    ) {
                        searchViewModel.abandonCurrentSearch()
                        backFrom(entry)
                    }
                },
                onMemeClick = { result ->
                    if (searchAsYouType) historyViewModel.record(searchState.query)
                    searchViewModel.open(result)
                    preview =
                        SearchPreview(
                            result.meme.id,
                            result.searchId,
                            result.rank,
                            result.impressionAtMs,
                            LongArray(searchState.results.size) { searchState.results[it].meme.id },
                        )
                },
            )
        }
    }
}

@Composable
private fun SearchResultViewer(
    opened: SearchPreview,
    onDeleted: (Long) -> Unit,
    onBack: () -> Unit,
) {
    val library: LibraryViewModel = hiltViewModel()
    LibraryActionErrors(library)
    val loaded by library.memes.collectAsStateWithLifecycle()
    val candidates = remember(opened) { ViewerCandidates(opened.candidateIds.asList()) }
    val memes = remember(loaded, candidates) { candidates.resolve(loaded.orEmpty()) }

    fun record(meme: Meme, action: (String, Meme, Int, Long) -> Unit) {
        val rank = candidates.rankOf(meme.id) ?: opened.rank
        if (rank > 0 && opened.impressionAtMs > 0) {
            action(opened.searchId, meme, rank, opened.impressionAtMs)
        }
    }
    LibraryViewer(
        memes = memes,
        initialId = opened.memeId,
        onDeleted = onDeleted,
        viewModel = library,
        onBack = onBack,
        onCopy = { record(it, library::recordSearchCopy) },
        onShare = { record(it, library::recordSearchShare) },
        onFavorite = { meme, favorite ->
            if (favorite) record(meme, library::recordSearchFavorite)
        },
    )
}

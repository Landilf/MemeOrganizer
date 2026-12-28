package ru.landilf.memeorganizer.presentation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import ru.landilf.memeorganizer.presentation.library.LibraryViewModel
import ru.landilf.memeorganizer.presentation.library.LibraryViewer
import ru.landilf.memeorganizer.presentation.search.SearchHistoryViewModel
import ru.landilf.memeorganizer.presentation.search.SearchScreen
import ru.landilf.memeorganizer.presentation.search.SearchViewModel

private const val SEARCH_CANDIDATE_IDS_KEY = "search_candidate_ids"
private const val REMOVED_IDS_KEY = "removed_result_ids"

internal fun NavGraphBuilder.searchDestinations(
    navController: NavHostController,
    searchAsYouType: Boolean,
    backFrom: (NavBackStackEntry) -> Boolean,
) {
    // Disable both halves of the return transition so VideoView leaves with the viewer.
    composable("search", popEnterTransition = { EnterTransition.None }) { entry ->
        val searchViewModel: SearchViewModel = hiltViewModel()
        LaunchedEffect(entry) {
            entry.savedStateHandle
                .getStateFlow(REMOVED_IDS_KEY, arrayListOf<Long>())
                .collect { removed ->
                    if (removed.isNotEmpty()) {
                        searchViewModel.removeResults(removed.toSet())
                        entry.savedStateHandle[REMOVED_IDS_KEY] =
                            arrayListOf<Long>()
                    }
                }
        }
        LaunchedEffect(entry) {
            entry.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                searchViewModel.keepEncoderReady()
            }
        }
        val historyViewModel: SearchHistoryViewModel = hiltViewModel()
        val historyState by historyViewModel.state.collectAsStateWithLifecycle()
        val searchState by searchViewModel.state.collectAsStateWithLifecycle()
        SearchScreen(
            state = searchState,
            onQueryChanged = { query ->
                searchViewModel.updateQuery(query, searchAsYouType)
            },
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
                searchViewModel.open(result)
                navController.currentBackStackEntry
                    ?.savedStateHandle
                    ?.set(
                        SEARCH_CANDIDATE_IDS_KEY,
                        ArrayList(searchState.results.map { it.meme.id }),
                    )
                navController.navigate(
                    "viewer/${result.meme.id}?searchId=${result.searchId}" +
                        "&rank=${result.rank}&impressionAtMs=${result.impressionAtMs}"
                )
            },
        )
    }
    composable(
        route =
            "viewer/{memeId}?searchId={searchId}&rank={rank}&impressionAtMs={impressionAtMs}",
        popExitTransition = { ExitTransition.None },
        arguments =
            listOf(
                navArgument("searchId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument("rank") {
                    type = NavType.IntType
                    defaultValue = -1
                },
                navArgument("impressionAtMs") {
                    type = NavType.LongType
                    defaultValue = -1L
                },
            ),
    ) { entry ->
        val libraryViewModel: LibraryViewModel = hiltViewModel()
        LibraryActionErrors(libraryViewModel)
        val loadedMemes by libraryViewModel.memes.collectAsStateWithLifecycle()
        val memes = loadedMemes.orEmpty()
        val memeId = entry.arguments?.getString("memeId")?.toLongOrNull()
        val searchId = entry.arguments?.getString("searchId")
        val rank = entry.arguments?.getInt("rank") ?: -1
        val impressionAtMs = entry.arguments?.getLong("impressionAtMs") ?: -1L
        val searchCandidateIds =
            remember(entry) {
                navController.previousBackStackEntry
                    ?.savedStateHandle
                    ?.get<ArrayList<Long>>(SEARCH_CANDIDATE_IDS_KEY)
                    ?.toList()
            }
        val candidates =
            remember(searchId, searchCandidateIds) {
                if (searchId == null) null
                else ViewerCandidates(searchCandidateIds.orEmpty())
            }
        val viewerMemes =
            remember(memes, candidates) { candidates?.resolve(memes) ?: memes }
        if (memeId != null)
            LibraryViewer(
                memes = viewerMemes,
                initialId = memeId,
                onDeleted = { id ->
                    navController.previousBackStackEntry?.savedStateHandle?.let {
                        state ->
                        val old =
                            state.get<ArrayList<Long>>(REMOVED_IDS_KEY).orEmpty()
                        state[REMOVED_IDS_KEY] = ArrayList(old + id)
                    }
                },
                viewModel = libraryViewModel,
                onBack = { backFrom(entry) },
                onCopy = { meme ->
                    val actionRank = candidates?.rankOf(meme.id) ?: rank
                    if (searchId != null && actionRank > 0 && impressionAtMs > 0) {
                        libraryViewModel.recordSearchCopy(
                            searchId,
                            meme,
                            actionRank,
                            impressionAtMs,
                        )
                    }
                },
                onShare = { meme ->
                    val actionRank = candidates?.rankOf(meme.id) ?: rank
                    if (searchId != null && actionRank > 0 && impressionAtMs > 0) {
                        libraryViewModel.recordSearchShare(
                            searchId,
                            meme,
                            actionRank,
                            impressionAtMs,
                        )
                    }
                },
                onFavorite = { meme, isFavorite ->
                    val actionRank = candidates?.rankOf(meme.id) ?: rank
                    if (
                        isFavorite &&
                            searchId != null &&
                            actionRank > 0 &&
                            impressionAtMs > 0
                    ) {
                        libraryViewModel.recordSearchFavorite(
                            searchId,
                            meme,
                            actionRank,
                            impressionAtMs,
                        )
                    }
                },
            )
    }
}
